#pragma once

#include <atomic>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <fcntl.h>
#include <linux/input.h>
#include <linux/uinput.h>
#include <mutex>
#include <poll.h>
#include <string>
#include <sys/ioctl.h>
#include <thread>
#include <time.h>
#include <unistd.h>

#include "so2_dsp_engine.h"

namespace so2_fortress {

struct TouchDeviceInfo {
    std::string path;
    int minX = 0;
    int maxX = 0;
    int minY = 0;
    int maxY = 0;
    bool valid = false;
};

static inline bool test_bit(const uint8_t *bits, int bit) {
    return (bits[bit / 8] & (1u << (bit % 8))) != 0;
}

static inline int64_t monotonic_ms() {
    struct timespec ts{};
    if (clock_gettime(CLOCK_MONOTONIC, &ts) == 0) {
        return static_cast<int64_t>(ts.tv_sec) * 1000LL + static_cast<int64_t>(ts.tv_nsec) / 1000000LL;
    }
    return 0;
}

// Read-only hardware touchscreen discovery for diagnostics & live direct teleport injection
static inline TouchDeviceInfo probe_touchscreen_readonly() {
    TouchDeviceInfo info;
    for (int i = 0; i < 32; ++i) {
        char buf[64];
        snprintf(buf, sizeof(buf), "/dev/input/event%d", i);
        int fd = open(buf, O_RDONLY | O_NONBLOCK);
        if (fd < 0) continue;

        char devName[128] = {0};
        (void)ioctl(fd, EVIOCGNAME(sizeof(devName) - 1), devName);
        if (strstr(devName, "so2-") != nullptr ||
            strstr(devName, "uinput") != nullptr ||
            strstr(devName, "touchrelay") != nullptr ||
            strstr(devName, "virtual") != nullptr) {
            close(fd);
            continue;
        }

        uint8_t evBits[(EV_MAX / 8) + 1] = {0};
        uint8_t absBits[(ABS_MAX / 8) + 1] = {0};
        if (ioctl(fd, EVIOCGBIT(0, sizeof(evBits)), evBits) >= 0 && test_bit(evBits, EV_ABS)) {
            if (ioctl(fd, EVIOCGBIT(EV_ABS, sizeof(absBits)), absBits) >= 0 &&
                test_bit(absBits, ABS_MT_POSITION_X) &&
                test_bit(absBits, ABS_MT_POSITION_Y)) {
                struct input_absinfo absX{};
                struct input_absinfo absY{};
                if (ioctl(fd, EVIOCGABS(ABS_MT_POSITION_X), &absX) >= 0 &&
                    ioctl(fd, EVIOCGABS(ABS_MT_POSITION_Y), &absY) >= 0 &&
                    absX.maximum > 0 && absY.maximum > 0) {
                    info.path = buf;
                    info.minX = absX.minimum;
                    info.maxX = absX.maximum;
                    info.minY = absY.minimum;
                    info.maxY = absY.maximum;
                    info.valid = true;
                    close(fd);
                    return info;
                }
            }
        }
        close(fd);
    }
    return info;
}

// Thread-safe Hyper-Touch Direct Bus (/dev/uinput + live /dev/input/eventX instant zero-trail teleport loop)
class DirectTouchBus {
public:
    static DirectTouchBus &instance() {
        static DirectTouchBus inst;
        return inst;
    }

    bool open_bus(int width, int height) {
        std::lock_guard<std::mutex> lock(mu_);
        if (fd_ >= 0) {
            ensure_reader_started_locked();
            return true;
        }

        TouchDeviceInfo hw = probe_touchscreen_readonly();
        int maxW = (hw.valid && hw.maxX > 320) ? hw.maxX : (width > 320 ? width : 1080);
        int maxH = (hw.valid && hw.maxY > 320) ? hw.maxY : (height > 320 ? height : 2400);

        int fd = open("/dev/uinput", O_WRONLY | O_NONBLOCK);
        if (fd < 0) {
            return false;
        }

        bool ok = true;
        ok = ok && (ioctl(fd, UI_SET_EVBIT, EV_KEY) >= 0);
        ok = ok && (ioctl(fd, UI_SET_KEYBIT, BTN_TOUCH) >= 0);
        ok = ok && (ioctl(fd, UI_SET_EVBIT, EV_ABS) >= 0);
        ok = ok && (ioctl(fd, UI_SET_ABSBIT, ABS_MT_SLOT) >= 0);
        ok = ok && (ioctl(fd, UI_SET_ABSBIT, ABS_MT_TRACKING_ID) >= 0);
        ok = ok && (ioctl(fd, UI_SET_ABSBIT, ABS_MT_POSITION_X) >= 0);
        ok = ok && (ioctl(fd, UI_SET_ABSBIT, ABS_MT_POSITION_Y) >= 0);
        ok = ok && (ioctl(fd, UI_SET_ABSBIT, ABS_MT_TOUCH_MAJOR) >= 0);
        ok = ok && (ioctl(fd, UI_SET_PROPBIT, INPUT_PROP_DIRECT) >= 0);

        if (!ok) {
            close(fd);
            return false;
        }

        struct uinput_user_dev udev{};
        snprintf(udev.name, UINPUT_MAX_NAME_SIZE, "fts_ts");
        udev.id.bustype = BUS_I2C;
        udev.id.vendor = 0x18D1;
        udev.id.product = 0x4901;
        udev.id.version = 2;

        udev.absmin[ABS_MT_SLOT] = 0;
        udev.absmax[ABS_MT_SLOT] = 9;
        udev.absmin[ABS_MT_TRACKING_ID] = 0;
        udev.absmax[ABS_MT_TRACKING_ID] = 65535;
        udev.absmin[ABS_MT_POSITION_X] = 0;
        udev.absmax[ABS_MT_POSITION_X] = maxW;
        udev.absmin[ABS_MT_POSITION_Y] = 0;
        udev.absmax[ABS_MT_POSITION_Y] = maxH;
        udev.absmin[ABS_MT_TOUCH_MAJOR] = 0;
        udev.absmax[ABS_MT_TOUCH_MAJOR] = 255;

        if (write(fd, &udev, sizeof(udev)) != static_cast<ssize_t>(sizeof(udev)) ||
            ioctl(fd, UI_DEV_CREATE) < 0) {
            close(fd);
            return false;
        }

        fd_ = fd;
        maxW_ = maxW;
        maxH_ = maxH;
        hwTouchPath_ = hw.valid ? hw.path : "";
        ensure_reader_started_locked();
        return true;
    }

    bool is_open() {
        std::lock_guard<std::mutex> lock(mu_);
        return fd_ >= 0;
    }

    bool is_reader_active() const {
        return readerActive_.load();
    }

    uint64_t jumps_injected() const {
        return jumpsInjected_.load();
    }

    void close_bus() {
        stopRequested_.store(true);
        std::thread toJoin;
        {
            std::lock_guard<std::mutex> lock(mu_);
            if (worker_.joinable()) {
                toJoin = std::move(worker_);
            }
        }
        if (toJoin.joinable()) {
            toJoin.join();
        }
        std::lock_guard<std::mutex> lock(mu_);
        readerActive_.store(false);
        if (fd_ >= 0) {
            ioctl(fd_, UI_DEV_DESTROY);
            close(fd_);
            fd_ = -1;
        }
    }

    // Atomic single-frame zero-trail teleport burst:
    // Down at (x, y) -> Instant single SYN_REPORT jump to (x + dx, y + dy) -> Release.
    // Zero intermediate steps, so the crosshair snaps directly to destination.
    bool dispatch_micro_pulse(int x, int y, int dx, int dy) {
        std::lock_guard<std::mutex> lock(mu_);
        return dispatch_atomic_teleport_locked(x, y, dx, dy);
    }

private:
    DirectTouchBus() = default;
    ~DirectTouchBus() { close_bus(); }

    static inline int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    void emit_raw_locked(uint16_t type, uint16_t code, int32_t value) {
        struct input_event ev{};
        ev.type = type;
        ev.code = code;
        ev.value = value;
        (void)write(fd_, &ev, sizeof(ev));
    }

    bool dispatch_atomic_teleport_locked(int x, int y, int dx, int dy) {
        if (fd_ < 0) return false;
        if (dx == 0 && dy == 0) return false;

        int sx = clamp(x, 16, maxW_ - 16);
        int sy = clamp(y, 16, maxH_ - 16);
        int ex = clamp(sx + dx, 8, maxW_ - 8);
        int ey = clamp(sy + dy, 8, maxH_ - 8);
        if (ex == sx && ey == sy) return false;

        int tid = (++trackingId_ & 0x7FFF) + 1;

        // Frame 1: Anchor touch down on isolated virtual slot 9
        emit_raw_locked(EV_ABS, ABS_MT_SLOT, 9);
        emit_raw_locked(EV_ABS, ABS_MT_TRACKING_ID, tid);
        emit_raw_locked(EV_ABS, ABS_MT_POSITION_X, sx);
        emit_raw_locked(EV_ABS, ABS_MT_POSITION_Y, sy);
        emit_raw_locked(EV_ABS, ABS_MT_TOUCH_MAJOR, 10);
        emit_raw_locked(EV_KEY, BTN_TOUCH, 1);
        emit_raw_locked(EV_SYN, SYN_REPORT, 0);

        // Frame 2: Instantaneous 1-packet teleport to (ex, ey) — zero intermediate trail!
        emit_raw_locked(EV_ABS, ABS_MT_SLOT, 9);
        emit_raw_locked(EV_ABS, ABS_MT_POSITION_X, ex);
        emit_raw_locked(EV_ABS, ABS_MT_POSITION_Y, ey);
        emit_raw_locked(EV_SYN, SYN_REPORT, 0);

        // Frame 3: Clean lift so user's real finger retains full uninterrupted control
        emit_raw_locked(EV_ABS, ABS_MT_SLOT, 9);
        emit_raw_locked(EV_ABS, ABS_MT_TRACKING_ID, -1);
        emit_raw_locked(EV_KEY, BTN_TOUCH, 0);
        emit_raw_locked(EV_SYN, SYN_REPORT, 0);

        jumpsInjected_.fetch_add(1);
        return true;
    }

    void ensure_reader_started_locked() {
        if (worker_.joinable() || hwTouchPath_.empty()) return;
        int testFd = open(hwTouchPath_.c_str(), O_RDONLY | O_NONBLOCK);
        if (testFd < 0) {
            readerActive_.store(false);
            return;
        }
        close(testFd);
        stopRequested_.store(false);
        std::string devPath = hwTouchPath_;
        int spanX = maxW_;
        int spanY = maxH_;
        worker_ = std::thread([this, devPath, spanX, spanY]() {
            run_reader_loop(devPath, spanX, spanY);
        });
    }

    struct SlotState {
        bool active = false;
        bool hasPrev = false;
        int x = 0;
        int y = 0;
        int prevX = 0;
        int prevY = 0;
        bool dirty = false;
    };

    void run_reader_loop(const std::string &devPath, int spanX, int spanY) {
        int rfd = open(devPath.c_str(), O_RDONLY | O_NONBLOCK);
        if (rfd < 0) {
            readerActive_.store(false);
            return;
        }
        readerActive_.store(true);

        SlotState slots[8];
        int curSlot = 0;
        so2_dsp::OneEuroState stX{}, stY{};
        int64_t lastFrameMs = monotonic_ms();
        int64_t lastInjectMs = 0;

        struct pollfd pfd{};
        pfd.fd = rfd;
        pfd.events = POLLIN;
        struct input_event evs[32];

        while (!stopRequested_.load()) {
            int pr = poll(&pfd, 1, 10);
            if (pr <= 0) continue;

            ssize_t n = read(rfd, evs, sizeof(evs));
            if (n <= 0) continue;
            int count = static_cast<int>(n / static_cast<ssize_t>(sizeof(struct input_event)));

            for (int i = 0; i < count; ++i) {
                const struct input_event &e = evs[i];
                if (e.type == EV_ABS) {
                    if (e.code == ABS_MT_SLOT) {
                        curSlot = (e.value >= 0 && e.value < 8) ? e.value : 0;
                    } else if (e.code == ABS_MT_TRACKING_ID) {
                        if (e.value < 0) {
                            slots[curSlot].active = false;
                            slots[curSlot].hasPrev = false;
                            slots[curSlot].dirty = false;
                        } else {
                            slots[curSlot].active = true;
                            slots[curSlot].hasPrev = false;
                        }
                    } else if (e.code == ABS_MT_POSITION_X) {
                        slots[curSlot].x = e.value;
                        slots[curSlot].dirty = true;
                    } else if (e.code == ABS_MT_POSITION_Y) {
                        slots[curSlot].y = e.value;
                        slots[curSlot].dirty = true;
                    }
                } else if (e.type == EV_SYN && e.code == SYN_REPORT) {
                    int64_t nowMs = monotonic_ms();
                    float dtSec = static_cast<float>(nowMs - lastFrameMs) / 1000.0f;
                    if (dtSec < 0.001f || dtSec > 0.05f) dtSec = 0.004166f;
                    lastFrameMs = nowMs;

                    for (int s = 0; s < 8; ++s) {
                        SlotState &sl = slots[s];
                        if (!sl.active || !sl.dirty) continue;
                        sl.dirty = false;
                        if (!sl.hasPrev) {
                            sl.prevX = sl.x;
                            sl.prevY = sl.y;
                            sl.hasPrev = true;
                            continue;
                        }
                        int dx = sl.x - sl.prevX;
                        int dy = sl.y - sl.prevY;
                        sl.prevX = sl.x;
                        sl.prevY = sl.y;

                        int mag = std::abs(dx) + std::abs(dy);
                        // Keep small touch deltas and one-event-per-display-frame input;
                        // the previous 3px/12ms thresholds dropped short swipes.
                        if (mag >= 1 && (nowMs - lastInjectMs) >= 4) {
                            int jx = 0, jy = 0;
                            so2_dsp::InputDspEngine::instance().compute_teleport_jump(
                                static_cast<float>(dx), static_cast<float>(dy),
                                stX, stY, dtSec, spanX, spanY, jx, jy);
                            if (std::abs(jx) + std::abs(jy) >= 1) {
                                int anchorX = spanX / 2;
                                int anchorY = spanY / 2;
                                std::lock_guard<std::mutex> lock(mu_);
                                if (dispatch_atomic_teleport_locked(anchorX, anchorY, jx, jy)) {
                                    lastInjectMs = nowMs;
                                }
                            }
                        }
                    }
                }
            }
        }

        close(rfd);
        readerActive_.store(false);
    }

    std::mutex mu_;
    std::thread worker_;
    std::atomic<bool> stopRequested_{false};
    std::atomic<bool> readerActive_{false};
    std::atomic<uint64_t> jumpsInjected_{0};
    std::string hwTouchPath_;
    int fd_ = -1;
    int maxW_ = 1080;
    int maxH_ = 2400;
    int trackingId_ = 100;
};

} // namespace so2_fortress
