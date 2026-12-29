#pragma once

#include <cstdint>
#include <cstdio>
#include <cstring>
#include <fcntl.h>
#include <linux/input.h>
#include <string>
#include <sys/ioctl.h>
#include <unistd.h>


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

// Read-only hardware touchscreen discovery for diagnostics & live direct teleport injection
static inline TouchDeviceInfo probe_touchscreen_readonly() {
    TouchDeviceInfo info;
    for (int i = 0; i < 32; ++i) {
        char buf[64];
        snprintf(buf, sizeof(buf), "/dev/input/event%d", i);
        int fd = open(buf, O_RDONLY | O_NONBLOCK | O_CLOEXEC);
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

// v373: DirectTouchBus больше не открывает uinput-шину — единственные JNI-точки
// open_bus/dispatch_micro_pulse (m27/m29) никогда не вызывались из Java и удалены.
// Оставлены только геттеры, которые читают m28/m30/m31 (шина всегда закрыта).
class DirectTouchBus {
public:
    static DirectTouchBus &instance() {
        static DirectTouchBus inst;
        return inst;
    }

    bool is_open() const { return false; }

    bool is_reader_active() const { return false; }

    uint64_t jumps_injected() const { return 0; }

    void close_bus() {}

private:
    DirectTouchBus() = default;
};

} // namespace so2_fortress
