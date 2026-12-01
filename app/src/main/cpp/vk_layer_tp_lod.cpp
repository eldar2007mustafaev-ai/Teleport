#include <cstdint>
#include <cstring>
#include <mutex>
#include <unordered_map>

// Minimal Khronos Vulkan 1.0 + Layer Loader Interface ABI definitions (64-bit & 32-bit Android safe)
extern "C" {

typedef uint32_t VkFlags;
typedef uint32_t VkBool32;
typedef int32_t VkResult;
typedef int32_t VkStructureType;
typedef void* VkInstance;
typedef void* VkPhysicalDevice;
typedef void* VkDevice;
typedef uint64_t VkSampler;

#define VK_SUCCESS 0
#define VK_INCOMPLETE 5
#define VK_ERROR_INITIALIZATION_FAILED (-3)
#define VK_FALSE 0u
#define VK_TRUE 1u
#define VK_STRUCTURE_TYPE_LOADER_INSTANCE_CREATE_INFO 47
#define VK_STRUCTURE_TYPE_LOADER_DEVICE_CREATE_INFO 48
#define VK_LAYER_LINK_INFO 0
#define VK_MAX_EXTENSION_NAME_SIZE 256
#define VK_MAX_DESCRIPTION_SIZE 256
#define VK_LOD_CLAMP_NONE 1000.0f

typedef void (*PFN_vkVoidFunction)(void);
typedef PFN_vkVoidFunction (*PFN_vkGetInstanceProcAddr)(VkInstance, const char*);
typedef PFN_vkVoidFunction (*PFN_vkGetDeviceProcAddr)(VkDevice, const char*);

struct VkLayerProperties {
    char layerName[VK_MAX_EXTENSION_NAME_SIZE];
    uint32_t specVersion;
    uint32_t implementationVersion;
    char description[VK_MAX_DESCRIPTION_SIZE];
};

struct VkExtensionProperties {
    char extensionName[VK_MAX_EXTENSION_NAME_SIZE];
    uint32_t specVersion;
};

struct VkBaseInStructure {
    VkStructureType sType;
    const struct VkBaseInStructure* pNext;
};

struct VkLayerInstanceLink {
    struct VkLayerInstanceLink* pNext;
    PFN_vkGetInstanceProcAddr pfnNextGetInstanceProcAddr;
    PFN_vkVoidFunction pfnNextGetPhysicalDeviceProcAddr;
};

struct VkLayerInstanceCreateInfo {
    VkStructureType sType;
    const void* pNext;
    int32_t function;
    union {
        VkLayerInstanceLink* pLayerInfo;
        void* pfnSetInstanceLoaderData;
    } u;
};

struct VkLayerDeviceLink {
    struct VkLayerDeviceLink* pNext;
    PFN_vkGetInstanceProcAddr pfnNextGetInstanceProcAddr;
    PFN_vkGetDeviceProcAddr pfnNextGetDeviceProcAddr;
};

struct VkLayerDeviceCreateInfo {
    VkStructureType sType;
    const void* pNext;
    int32_t function;
    union {
        VkLayerDeviceLink* pLayerInfo;
        void* pfnSetDeviceLoaderData;
    } u;
};

struct VkInstanceCreateInfo {
    VkStructureType sType;
    const void* pNext;
    VkFlags flags;
    const void* pApplicationInfo;
    uint32_t enabledLayerCount;
    const char* const* ppEnabledLayerNames;
    uint32_t enabledExtensionCount;
    const char* const* ppEnabledExtensionNames;
};

struct VkDeviceCreateInfo {
    VkStructureType sType;
    const void* pNext;
    VkFlags flags;
    uint32_t queueCreateInfoCount;
    const void* pQueueCreateInfos;
    uint32_t enabledLayerCount;
    const char* const* ppEnabledLayerNames;
    uint32_t enabledExtensionCount;
    const char* const* ppEnabledExtensionNames;
    const void* pEnabledFeatures;
};

struct VkSamplerCreateInfo {
    VkStructureType sType;
    const void* pNext;
    VkFlags flags;
    int32_t magFilter;
    int32_t minFilter;
    int32_t mipmapMode;
    int32_t addressModeU;
    int32_t addressModeV;
    int32_t addressModeW;
    float mipLodBias;
    VkBool32 anisotropyEnable;
    float maxAnisotropy;
    VkBool32 compareEnable;
    int32_t compareOp;
    float minLod;
    float maxLod;
    int32_t borderColor;
    VkBool32 unnormalizedCoordinates;
};

struct VkNegotiateLayerInterface {
    int32_t sType;
    void* pNext;
    uint32_t loaderLayerInterfaceVersion;
    PFN_vkGetInstanceProcAddr pfnGetInstanceProcAddr;
    PFN_vkGetDeviceProcAddr pfnGetDeviceProcAddr;
    PFN_vkVoidFunction pfnGetPhysicalDeviceProcAddr;
};

typedef VkResult (*PFN_vkCreateInstance)(const VkInstanceCreateInfo*, const void*, VkInstance*);
typedef void (*PFN_vkDestroyInstance)(VkInstance, const void*);
typedef VkResult (*PFN_vkCreateDevice)(VkPhysicalDevice, const VkDeviceCreateInfo*, const void*, VkDevice*);
typedef void (*PFN_vkDestroyDevice)(VkDevice, const void*);
typedef VkResult (*PFN_vkCreateSampler)(VkDevice, const VkSamplerCreateInfo*, const void*, VkSampler*);

} // extern "C"

namespace {

constexpr const char* kLayerName = "VK_LAYER_TP_LOD";
constexpr const char* kLayerDesc = "Teleport PRO Full-Res Plasticine Texture LOD Layer";

struct InstanceDispatch {
    PFN_vkGetInstanceProcAddr getInstanceProcAddr = nullptr;
    PFN_vkDestroyInstance destroyInstance = nullptr;
    PFN_vkCreateDevice createDevice = nullptr;
};

struct DeviceDispatch {
    PFN_vkGetDeviceProcAddr getDeviceProcAddr = nullptr;
    PFN_vkDestroyDevice destroyDevice = nullptr;
    PFN_vkCreateSampler createSampler = nullptr;
};

std::mutex g_lock;
std::unordered_map<void*, InstanceDispatch> g_instMap;
std::unordered_map<void*, DeviceDispatch> g_devMap;

static inline void* dispatchKey(void* handle) {
    if (!handle) return nullptr;
    return *reinterpret_cast<void**>(handle);
}

static VkLayerInstanceCreateInfo* findInstanceChain(const VkInstanceCreateInfo* pCreateInfo) {
    auto* cur = reinterpret_cast<VkLayerInstanceCreateInfo*>(const_cast<void*>(pCreateInfo->pNext));
    while (cur) {
        if (cur->sType == VK_STRUCTURE_TYPE_LOADER_INSTANCE_CREATE_INFO && cur->function == VK_LAYER_LINK_INFO) {
            return cur;
        }
        cur = reinterpret_cast<VkLayerInstanceCreateInfo*>(const_cast<void*>(cur->pNext));
    }
    return nullptr;
}

static VkLayerDeviceCreateInfo* findDeviceChain(const VkDeviceCreateInfo* pCreateInfo) {
    auto* cur = reinterpret_cast<VkLayerDeviceCreateInfo*>(const_cast<void*>(pCreateInfo->pNext));
    while (cur) {
        if (cur->sType == VK_STRUCTURE_TYPE_LOADER_DEVICE_CREATE_INFO && cur->function == VK_LAYER_LINK_INFO) {
            return cur;
        }
        cur = reinterpret_cast<VkLayerDeviceCreateInfo*>(const_cast<void*>(cur->pNext));
    }
    return nullptr;
}

static VkResult tp_vkCreateInstance(
    const VkInstanceCreateInfo* pCreateInfo,
    const void* pAllocator,
    VkInstance* pInstance
) {
    VkLayerInstanceCreateInfo* chain = findInstanceChain(pCreateInfo);
    if (!chain || !chain->u.pLayerInfo) return VK_ERROR_INITIALIZATION_FAILED;

    PFN_vkGetInstanceProcAddr nextGipa = chain->u.pLayerInfo->pfnNextGetInstanceProcAddr;
    chain->u.pLayerInfo = chain->u.pLayerInfo->pNext;

    auto nextCreate = reinterpret_cast<PFN_vkCreateInstance>(nextGipa(nullptr, "vkCreateInstance"));
    if (!nextCreate) return VK_ERROR_INITIALIZATION_FAILED;

    VkResult res = nextCreate(pCreateInfo, pAllocator, pInstance);
    if (res != VK_SUCCESS || !pInstance || !*pInstance) return res;

    InstanceDispatch d{};
    d.getInstanceProcAddr = nextGipa;
    d.destroyInstance = reinterpret_cast<PFN_vkDestroyInstance>(nextGipa(*pInstance, "vkDestroyInstance"));
    d.createDevice = reinterpret_cast<PFN_vkCreateDevice>(nextGipa(*pInstance, "vkCreateDevice"));

    std::lock_guard<std::mutex> guard(g_lock);
    g_instMap[dispatchKey(*pInstance)] = d;
    return res;
}

static void tp_vkDestroyInstance(VkInstance instance, const void* pAllocator) {
    PFN_vkDestroyInstance nextDestroy = nullptr;
    {
        std::lock_guard<std::mutex> guard(g_lock);
        auto it = g_instMap.find(dispatchKey(instance));
        if (it != g_instMap.end()) {
            nextDestroy = it->second.destroyInstance;
            g_instMap.erase(it);
        }
    }
    if (nextDestroy) nextDestroy(instance, pAllocator);
}

static VkResult tp_vkCreateDevice(
    VkPhysicalDevice physicalDevice,
    const VkDeviceCreateInfo* pCreateInfo,
    const void* pAllocator,
    VkDevice* pDevice
) {
    VkLayerDeviceCreateInfo* chain = findDeviceChain(pCreateInfo);
    if (!chain || !chain->u.pLayerInfo) return VK_ERROR_INITIALIZATION_FAILED;

    PFN_vkGetInstanceProcAddr nextGipa = chain->u.pLayerInfo->pfnNextGetInstanceProcAddr;
    PFN_vkGetDeviceProcAddr nextGdpa = chain->u.pLayerInfo->pfnNextGetDeviceProcAddr;
    chain->u.pLayerInfo = chain->u.pLayerInfo->pNext;

    auto nextCreate = reinterpret_cast<PFN_vkCreateDevice>(nextGipa(nullptr, "vkCreateDevice"));
    if (!nextCreate) return VK_ERROR_INITIALIZATION_FAILED;

    VkResult res = nextCreate(physicalDevice, pCreateInfo, pAllocator, pDevice);
    if (res != VK_SUCCESS || !pDevice || !*pDevice) return res;

    DeviceDispatch d{};
    d.getDeviceProcAddr = nextGdpa;
    d.destroyDevice = reinterpret_cast<PFN_vkDestroyDevice>(nextGdpa(*pDevice, "vkDestroyDevice"));
    d.createSampler = reinterpret_cast<PFN_vkCreateSampler>(nextGdpa(*pDevice, "vkCreateSampler"));

    std::lock_guard<std::mutex> guard(g_lock);
    g_devMap[dispatchKey(*pDevice)] = d;
    return res;
}

static void tp_vkDestroyDevice(VkDevice device, const void* pAllocator) {
    PFN_vkDestroyDevice nextDestroy = nullptr;
    {
        std::lock_guard<std::mutex> guard(g_lock);
        auto it = g_devMap.find(dispatchKey(device));
        if (it != g_devMap.end()) {
            nextDestroy = it->second.destroyDevice;
            g_devMap.erase(it);
        }
    }
    if (nextDestroy) nextDestroy(device, pAllocator);
}

static VkResult tp_vkCreateSampler(
    VkDevice device,
    const VkSamplerCreateInfo* pCreateInfo,
    const void* pAllocator,
    VkSampler* pSampler
) {
    PFN_vkCreateSampler nextCreate = nullptr;
    {
        std::lock_guard<std::mutex> guard(g_lock);
        auto it = g_devMap.find(dispatchKey(device));
        if (it != g_devMap.end()) nextCreate = it->second.createSampler;
    }
    if (!nextCreate) return VK_ERROR_INITIALIZATION_FAILED;
    if (!pCreateInfo) return nextCreate(device, pCreateInfo, pAllocator, pSampler);

    // Override ONLY regular mipmapped 3D world/skin samplers (never break UI/shadow/unnormalized samplers!)
    VkSamplerCreateInfo mod = *pCreateInfo;
    if (!mod.unnormalizedCoordinates && !mod.compareEnable && mod.maxLod > 1.5f) {
        mod.mipLodBias = 12.0f;
        mod.minLod = (mod.maxLod >= 7.0f) ? 7.0f : (mod.maxLod * 0.85f);
        mod.anisotropyEnable = VK_FALSE;
        mod.maxAnisotropy = 1.0f;
        mod.magFilter = 1; // VK_FILTER_LINEAR (smooth plasticine, zero pixelated blocks!)
        mod.minFilter = 1; // VK_FILTER_LINEAR
        mod.mipmapMode = 0; // VK_SAMPLER_MIPMAP_MODE_NEAREST
    }
    return nextCreate(device, &mod, pAllocator, pSampler);
}

static VkResult fillLayerProps(uint32_t* pPropertyCount, VkLayerProperties* pProperties) {
    if (!pPropertyCount) return VK_SUCCESS;
    if (!pProperties) {
        *pPropertyCount = 1;
        return VK_SUCCESS;
    }
    if (*pPropertyCount == 0) return VK_INCOMPLETE;
    *pPropertyCount = 1;
    std::memset(pProperties, 0, sizeof(VkLayerProperties));
    std::strncpy(pProperties->layerName, kLayerName, VK_MAX_EXTENSION_NAME_SIZE - 1);
    std::strncpy(pProperties->description, kLayerDesc, VK_MAX_DESCRIPTION_SIZE - 1);
    pProperties->specVersion = (1u << 22) | (1u << 12);
    pProperties->implementationVersion = 1;
    return VK_SUCCESS;
}

} // namespace

extern "C" {

__attribute__((visibility("default")))
VkResult vkEnumerateInstanceLayerProperties(uint32_t* pPropertyCount, VkLayerProperties* pProperties) {
    return fillLayerProps(pPropertyCount, pProperties);
}

__attribute__((visibility("default")))
VkResult vkEnumerateDeviceLayerProperties(VkPhysicalDevice, uint32_t* pPropertyCount, VkLayerProperties* pProperties) {
    return fillLayerProps(pPropertyCount, pProperties);
}

__attribute__((visibility("default")))
VkResult vkEnumerateInstanceExtensionProperties(const char* pLayerName, uint32_t* pPropertyCount, VkExtensionProperties*) {
    if (pLayerName && std::strcmp(pLayerName, kLayerName) == 0) {
        if (pPropertyCount) *pPropertyCount = 0;
        return VK_SUCCESS;
    }
    return VK_ERROR_INITIALIZATION_FAILED;
}

__attribute__((visibility("default")))
VkResult vkEnumerateDeviceExtensionProperties(VkPhysicalDevice, const char* pLayerName, uint32_t* pPropertyCount, VkExtensionProperties*) {
    if (pLayerName && std::strcmp(pLayerName, kLayerName) == 0) {
        if (pPropertyCount) *pPropertyCount = 0;
        return VK_SUCCESS;
    }
    return VK_ERROR_INITIALIZATION_FAILED;
}

__attribute__((visibility("default")))
PFN_vkVoidFunction vkGetDeviceProcAddr(VkDevice device, const char* pName) {
    if (!pName) return nullptr;
    if (std::strcmp(pName, "vkGetDeviceProcAddr") == 0) return reinterpret_cast<PFN_vkVoidFunction>(&vkGetDeviceProcAddr);
    if (std::strcmp(pName, "vkDestroyDevice") == 0) return reinterpret_cast<PFN_vkVoidFunction>(&tp_vkDestroyDevice);
    if (std::strcmp(pName, "vkCreateSampler") == 0) return reinterpret_cast<PFN_vkVoidFunction>(&tp_vkCreateSampler);
    if (std::strcmp(pName, "vkEnumerateDeviceLayerProperties") == 0) return reinterpret_cast<PFN_vkVoidFunction>(&vkEnumerateDeviceLayerProperties);
    if (std::strcmp(pName, "vkEnumerateDeviceExtensionProperties") == 0) return reinterpret_cast<PFN_vkVoidFunction>(&vkEnumerateDeviceExtensionProperties);

    PFN_vkGetDeviceProcAddr nextGdpa = nullptr;
    {
        std::lock_guard<std::mutex> guard(g_lock);
        auto it = g_devMap.find(dispatchKey(device));
        if (it != g_devMap.end()) nextGdpa = it->second.getDeviceProcAddr;
    }
    return nextGdpa ? nextGdpa(device, pName) : nullptr;
}

__attribute__((visibility("default")))
PFN_vkVoidFunction vkGetInstanceProcAddr(VkInstance instance, const char* pName) {
    if (!pName) return nullptr;
    if (std::strcmp(pName, "vkGetInstanceProcAddr") == 0) return reinterpret_cast<PFN_vkVoidFunction>(&vkGetInstanceProcAddr);
    if (std::strcmp(pName, "vkGetDeviceProcAddr") == 0) return reinterpret_cast<PFN_vkVoidFunction>(&vkGetDeviceProcAddr);
    if (std::strcmp(pName, "vkCreateInstance") == 0) return reinterpret_cast<PFN_vkVoidFunction>(&tp_vkCreateInstance);
    if (std::strcmp(pName, "vkDestroyInstance") == 0) return reinterpret_cast<PFN_vkVoidFunction>(&tp_vkDestroyInstance);
    if (std::strcmp(pName, "vkCreateDevice") == 0) return reinterpret_cast<PFN_vkVoidFunction>(&tp_vkCreateDevice);
    if (std::strcmp(pName, "vkDestroyDevice") == 0) return reinterpret_cast<PFN_vkVoidFunction>(&tp_vkDestroyDevice);
    if (std::strcmp(pName, "vkCreateSampler") == 0) return reinterpret_cast<PFN_vkVoidFunction>(&tp_vkCreateSampler);
    if (std::strcmp(pName, "vkEnumerateInstanceLayerProperties") == 0) return reinterpret_cast<PFN_vkVoidFunction>(&vkEnumerateInstanceLayerProperties);
    if (std::strcmp(pName, "vkEnumerateDeviceLayerProperties") == 0) return reinterpret_cast<PFN_vkVoidFunction>(&vkEnumerateDeviceLayerProperties);
    if (std::strcmp(pName, "vkEnumerateInstanceExtensionProperties") == 0) return reinterpret_cast<PFN_vkVoidFunction>(&vkEnumerateInstanceExtensionProperties);
    if (std::strcmp(pName, "vkEnumerateDeviceExtensionProperties") == 0) return reinterpret_cast<PFN_vkVoidFunction>(&vkEnumerateDeviceExtensionProperties);

    PFN_vkGetInstanceProcAddr nextGipa = nullptr;
    {
        std::lock_guard<std::mutex> guard(g_lock);
        auto it = g_instMap.find(dispatchKey(instance));
        if (it != g_instMap.end()) nextGipa = it->second.getInstanceProcAddr;
    }
    return nextGipa ? nextGipa(instance, pName) : nullptr;
}

__attribute__((visibility("default")))
VkResult vkNegotiateLoaderLayerInterfaceVersion(VkNegotiateLayerInterface* pVersionStruct) {
    if (!pVersionStruct) return VK_ERROR_INITIALIZATION_FAILED;
    if (pVersionStruct->loaderLayerInterfaceVersion > 2) {
        pVersionStruct->loaderLayerInterfaceVersion = 2;
    }
    pVersionStruct->pfnGetInstanceProcAddr = &vkGetInstanceProcAddr;
    pVersionStruct->pfnGetDeviceProcAddr = &vkGetDeviceProcAddr;
    pVersionStruct->pfnGetPhysicalDeviceProcAddr = nullptr;
    return VK_SUCCESS;
}

} // extern "C"
