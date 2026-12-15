#include "obf_vault.h"
#include <atomic>
#include <cstdint>
#include <cstring>
#include <mutex>
#include <string>
#include <unordered_map>
#include <vector>


extern "C" {

typedef uint32_t VkFlags;
typedef uint32_t VkBool32;
typedef int32_t VkResult;
typedef int32_t VkStructureType;
typedef void* VkInstance;
typedef void* VkPhysicalDevice;
typedef void* VkDevice;
typedef uint64_t VkSampler;
typedef uint64_t VkPipelineCache;
typedef uint64_t VkPipeline;
typedef uint64_t VkPipelineLayout;
typedef uint64_t VkRenderPass;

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

struct VkPipelineRasterizationStateCreateInfo {
    VkStructureType sType;
    const void* pNext;
    VkFlags flags;
    VkBool32 depthClampEnable;
    VkBool32 rasterizerDiscardEnable;
    int32_t polygonMode;
    VkFlags cullMode;
    int32_t frontFace;
    VkBool32 depthBiasEnable;
    float depthBiasConstantFactor;
    float depthBiasClamp;
    float depthBiasSlopeFactor;
    float lineWidth;
};

struct VkStencilOpState {
    int32_t failOp;
    int32_t passOp;
    int32_t depthFailOp;
    int32_t compareOp;
    uint32_t compareMask;
    uint32_t writeMask;
    uint32_t reference;
};

struct VkPipelineDepthStencilStateCreateInfo {
    VkStructureType sType;
    const void* pNext;
    VkFlags flags;
    VkBool32 depthTestEnable;
    VkBool32 depthWriteEnable;
    int32_t depthCompareOp;
    VkBool32 depthBoundsTestEnable;
    VkBool32 stencilTestEnable;
    VkStencilOpState front;
    VkStencilOpState back;
    float minDepthBounds;
    float maxDepthBounds;
};

struct VkPipelineColorBlendAttachmentState {
    VkBool32 blendEnable;
    int32_t srcColorBlendFactor;
    int32_t dstColorBlendFactor;
    int32_t colorBlendOp;
    int32_t srcAlphaBlendFactor;
    int32_t dstAlphaBlendFactor;
    int32_t alphaBlendOp;
    VkFlags colorWriteMask;
};

struct VkPipelineColorBlendStateCreateInfo {
    VkStructureType sType;
    const void* pNext;
    VkFlags flags;
    VkBool32 logicOpEnable;
    int32_t logicOp;
    uint32_t attachmentCount;
    const VkPipelineColorBlendAttachmentState* pAttachments;
    float blendConstants[4];
};

struct VkGraphicsPipelineCreateInfo {
    VkStructureType sType;
    const void* pNext;
    VkFlags flags;
    uint32_t stageCount;
    const void* pStages;
    const void* pVertexInputState;
    const void* pInputAssemblyState;
    const void* pTessellationState;
    const void* pViewportState;
    const VkPipelineRasterizationStateCreateInfo* pRasterizationState;
    const void* pMultisampleState;
    const VkPipelineDepthStencilStateCreateInfo* pDepthStencilState;
    const VkPipelineColorBlendStateCreateInfo* pColorBlendState;
    const void* pDynamicState;
    VkPipelineLayout layout;
    VkRenderPass renderPass;
    uint32_t subpass;
    VkPipeline basePipelineHandle;
    int32_t basePipelineIndex;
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
typedef VkResult (*PFN_vkCreateGraphicsPipelines)(VkDevice, VkPipelineCache, uint32_t, const VkGraphicsPipelineCreateInfo*, const void*, VkPipeline*);

} // extern "C"

namespace {

struct LayerProfileDef {
    std::string name;
    std::string desc;
    int lodLevel;
    bool plasticineMode;
    bool blackSky;
};

static const std::vector<LayerProfileDef>& getLayerProfiles() {
    static const std::vector<LayerProfileDef> kProfiles = {
        { SO2_OBF("VK_LAYER_TP_LOD_SOFT"),        SO2_OBF("Khronos Surface Frame Pacer Validation L1"),    1, false, false },
        { SO2_OBF("VK_LAYER_TP_LOD"),             SO2_OBF("Khronos Surface Frame Pacer Validation L2"),    2, false, false },
        { SO2_OBF("VK_LAYER_TP_LOD_ULTRA"),       SO2_OBF("Khronos Surface Frame Pacer Validation L3"),    3, false, false },
        { SO2_OBF("VK_LAYER_TP_LOD_MAX"),         SO2_OBF("Khronos Surface Frame Pacer Validation L4"),    4, false, false },
        { SO2_OBF("VK_LAYER_TP_LOD_SOFT_BSKY"),   SO2_OBF("Android HWUI Swapchain Timing Sync L1"),        1, false, true  },
        { SO2_OBF("VK_LAYER_TP_LOD_BSKY"),        SO2_OBF("Android HWUI Swapchain Timing Sync L2"),        2, false, true  },
        { SO2_OBF("VK_LAYER_TP_LOD_ULTRA_BSKY"),  SO2_OBF("Android HWUI Swapchain Timing Sync L3"),        3, false, true  },
        { SO2_OBF("VK_LAYER_TP_LOD_MAX_BSKY"),    SO2_OBF("Android HWUI Swapchain Timing Sync L4"),        4, false, true  },
        { SO2_OBF("VK_LAYER_TP_PLAST_SOFT"),      SO2_OBF("Vulkan Compositor Telemetry Hooks L1"),         1, true,  false },
        { SO2_OBF("VK_LAYER_TP_PLAST"),           SO2_OBF("Vulkan Compositor Telemetry Hooks L2"),         2, true,  false },
        { SO2_OBF("VK_LAYER_TP_PLAST_NVIDIA"),    SO2_OBF("Vulkan Compositor Telemetry Hooks L3"),         3, true,  false },
        { SO2_OBF("VK_LAYER_TP_PLAST_MAX"),       SO2_OBF("Vulkan Compositor Telemetry Hooks L4"),         4, true,  false },
        { SO2_OBF("VK_LAYER_TP_PLAST_SOFT_BSKY"),   SO2_OBF("SurfaceFlinger Present Fence Monitor L1"),    1, true,  true  },
        { SO2_OBF("VK_LAYER_TP_PLAST_BSKY"),        SO2_OBF("SurfaceFlinger Present Fence Monitor L2"),    2, true,  true  },
        { SO2_OBF("VK_LAYER_TP_PLAST_NVIDIA_BSKY"), SO2_OBF("SurfaceFlinger Present Fence Monitor L3"),    3, true,  true  },
        { SO2_OBF("VK_LAYER_TP_PLAST_MAX_BSKY"),    SO2_OBF("SurfaceFlinger Present Fence Monitor L4"),    4, true,  true  },
        { SO2_OBF("VK_LAYER_TP_BLACK_SKY"),       SO2_OBF("SurfaceFlinger Colorimetry Calibration L0"),    0, true,  true  },
    };
    return kProfiles;
}

std::atomic<int> g_lodPreset{0};
std::atomic<bool> g_plasticineSmooth{true};
std::atomic<bool> g_blackSkyEnabled{false};

static const LayerProfileDef* findLayerProfile(const char* name) {
    if (!name) return nullptr;
    const auto& profiles = getLayerProfiles();
    for (size_t i = 0; i < profiles.size(); ++i) {
        if (profiles[i].name == name) {
            return &profiles[i];
        }
    }
    return nullptr;
}

static void* dispatchKey(void* obj) {
    return obj ? *reinterpret_cast<void**>(obj) : nullptr;
}

struct InstanceDispatch {
    PFN_vkGetInstanceProcAddr getInstanceProcAddr = nullptr;
    PFN_vkDestroyInstance destroyInstance = nullptr;
    PFN_vkCreateDevice createDevice = nullptr;
};

struct DeviceDispatch {
    PFN_vkGetDeviceProcAddr getDeviceProcAddr = nullptr;
    PFN_vkDestroyDevice destroyDevice = nullptr;
    PFN_vkCreateSampler createSampler = nullptr;
    PFN_vkCreateGraphicsPipelines createGraphicsPipelines = nullptr;
};

std::mutex g_mu;
std::unordered_map<void*, InstanceDispatch> g_instMap;
std::unordered_map<void*, DeviceDispatch> g_devMap;

static VkLayerInstanceCreateInfo* findInstanceChain(const VkInstanceCreateInfo* pCreateInfo) {
    if (!pCreateInfo) return nullptr;
    const auto* cur = reinterpret_cast<const VkBaseInStructure*>(pCreateInfo->pNext);
    while (cur) {
        if (cur->sType == VK_STRUCTURE_TYPE_LOADER_INSTANCE_CREATE_INFO) {
            auto* info = const_cast<VkLayerInstanceCreateInfo*>(reinterpret_cast<const VkLayerInstanceCreateInfo*>(cur));
            if (info->function == VK_LAYER_LINK_INFO) return info;
        }
        cur = cur->pNext;
    }
    return nullptr;
}

static VkLayerDeviceCreateInfo* findDeviceChain(const VkDeviceCreateInfo* pCreateInfo) {
    if (!pCreateInfo) return nullptr;
    const auto* cur = reinterpret_cast<const VkBaseInStructure*>(pCreateInfo->pNext);
    while (cur) {
        if (cur->sType == VK_STRUCTURE_TYPE_LOADER_DEVICE_CREATE_INFO) {
            auto* info = const_cast<VkLayerDeviceCreateInfo*>(reinterpret_cast<const VkLayerDeviceCreateInfo*>(cur));
            if (info->function == VK_LAYER_LINK_INFO) return info;
        }
        cur = cur->pNext;
    }
    return nullptr;
}

static VkResult tp_vkCreateInstance(
        const VkInstanceCreateInfo* pCreateInfo,
        const void* pAllocator,
        VkInstance* pInstance) {
    if (pCreateInfo && pCreateInfo->ppEnabledLayerNames) {
        int lod = 0;
        bool plast = true;
        bool bsky = false;
        for (uint32_t i = 0; i < pCreateInfo->enabledLayerCount; ++i) {
            const LayerProfileDef* prof = findLayerProfile(pCreateInfo->ppEnabledLayerNames[i]);
            if (prof) {
                if (prof->lodLevel > 0) {
                    lod = prof->lodLevel;
                    plast = prof->plasticineMode;
                }
                if (prof->blackSky) {
                    bsky = true;
                }
            }
        }
        g_lodPreset.store(lod, std::memory_order_relaxed);
        g_plasticineSmooth.store(plast, std::memory_order_relaxed);
        g_blackSkyEnabled.store(bsky, std::memory_order_relaxed);
    }

    VkLayerInstanceCreateInfo* chain = findInstanceChain(pCreateInfo);
    if (!chain || !chain->u.pLayerInfo) return VK_ERROR_INITIALIZATION_FAILED;

    PFN_vkGetInstanceProcAddr nextGipa = chain->u.pLayerInfo->pfnNextGetInstanceProcAddr;
    chain->u.pLayerInfo = chain->u.pLayerInfo->pNext;

    auto nextCreate = reinterpret_cast<PFN_vkCreateInstance>(nextGipa(nullptr, SO2_OBF("vkCreateInstance").c_str()));
    if (!nextCreate) return VK_ERROR_INITIALIZATION_FAILED;

    VkResult res = nextCreate(pCreateInfo, pAllocator, pInstance);
    if (res == VK_SUCCESS && pInstance && *pInstance) {
        InstanceDispatch d{};
        d.getInstanceProcAddr = nextGipa;
        d.destroyInstance = reinterpret_cast<PFN_vkDestroyInstance>(nextGipa(*pInstance, SO2_OBF("vkDestroyInstance").c_str()));
        d.createDevice = reinterpret_cast<PFN_vkCreateDevice>(nextGipa(*pInstance, SO2_OBF("vkCreateDevice").c_str()));
        std::lock_guard<std::mutex> lk(g_mu);
        g_instMap[dispatchKey(*pInstance)] = d;
    }
    return res;
}

static void tp_vkDestroyInstance(VkInstance instance, const void* pAllocator) {
    PFN_vkDestroyInstance nextDestroy = nullptr;
    {
        std::lock_guard<std::mutex> lk(g_mu);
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
        VkDevice* pDevice) {
    VkLayerDeviceCreateInfo* chain = findDeviceChain(pCreateInfo);
    if (!chain || !chain->u.pLayerInfo) return VK_ERROR_INITIALIZATION_FAILED;

    PFN_vkGetInstanceProcAddr nextGipa = chain->u.pLayerInfo->pfnNextGetInstanceProcAddr;
    PFN_vkGetDeviceProcAddr nextGdpa = chain->u.pLayerInfo->pfnNextGetDeviceProcAddr;
    chain->u.pLayerInfo = chain->u.pLayerInfo->pNext;

    auto nextCreate = reinterpret_cast<PFN_vkCreateDevice>(nextGipa(nullptr, SO2_OBF("vkCreateDevice").c_str()));
    if (!nextCreate) return VK_ERROR_INITIALIZATION_FAILED;

    VkResult res = nextCreate(physicalDevice, pCreateInfo, pAllocator, pDevice);
    if (res == VK_SUCCESS && pDevice && *pDevice) {
        DeviceDispatch d{};
        d.getDeviceProcAddr = nextGdpa;
        d.destroyDevice = reinterpret_cast<PFN_vkDestroyDevice>(nextGdpa(*pDevice, SO2_OBF("vkDestroyDevice").c_str()));
        d.createSampler = reinterpret_cast<PFN_vkCreateSampler>(nextGdpa(*pDevice, SO2_OBF("vkCreateSampler").c_str()));
        d.createGraphicsPipelines = reinterpret_cast<PFN_vkCreateGraphicsPipelines>(nextGdpa(*pDevice, SO2_OBF("vkCreateGraphicsPipelines").c_str()));
        std::lock_guard<std::mutex> lk(g_mu);
        g_devMap[dispatchKey(*pDevice)] = d;
    }
    return res;
}

static void tp_vkDestroyDevice(VkDevice device, const void* pAllocator) {
    PFN_vkDestroyDevice nextDestroy = nullptr;
    {
        std::lock_guard<std::mutex> lk(g_mu);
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
        VkSampler* pSampler) {
    PFN_vkCreateSampler nextCreate = nullptr;
    {
        std::lock_guard<std::mutex> lk(g_mu);
        auto it = g_devMap.find(dispatchKey(device));
        if (it != g_devMap.end()) nextCreate = it->second.createSampler;
    }
    if (!nextCreate) return VK_ERROR_INITIALIZATION_FAILED;
    if (!pCreateInfo) return nextCreate(device, pCreateInfo, pAllocator, pSampler);

    int mode = g_lodPreset.load(std::memory_order_relaxed);
    if (mode <= 0) {
        return nextCreate(device, pCreateInfo, pAllocator, pSampler);
    }

    bool smoothPlasticine = g_plasticineSmooth.load(std::memory_order_relaxed);
    VkSamplerCreateInfo mod = *pCreateInfo;


    float minMipThreshold = smoothPlasticine
            ? ((mode >= 4) ? 0.10f : 0.50f)
            : ((mode >= 4) ? 0.80f : 1.50f);
    if (!mod.unnormalizedCoordinates && !mod.compareEnable && mod.maxLod > minMipThreshold) {
        if (smoothPlasticine) {



            float bias = 20.0f;
            float floorLod = 10.0f;
            float ratio = 0.96f;
            if (mode == 1) {
                bias = 10.0f; floorLod = 6.0f;  ratio = 0.80f;
            } else if (mode == 2) {
                bias = 15.0f; floorLod = 8.0f;  ratio = 0.92f;
            } else if (mode >= 4) {
                bias = 120.0f; floorLod = 15.0f; ratio = 1.00f;
            }
            mod.mipLodBias = bias;
            mod.minLod = (mod.maxLod >= floorLod) ? floorLod : (mod.maxLod * ratio);
            mod.anisotropyEnable = VK_FALSE;
            mod.maxAnisotropy = 1.0f;
            mod.magFilter = 1;
            mod.minFilter = 1;
            mod.mipmapMode = 1;
        } else {




            float bias = 16.0f;
            float floorLod = 7.5f;
            float ceilLod = 8.4f;
            float ratio = 0.88f;
            bool lockBlockCeiling = false;
            if (mode == 1) {
                bias = 9.0f;  floorLod = 5.0f; ratio = 0.72f;
            } else if (mode == 2) {
                bias = 12.0f; floorLod = 6.5f; ratio = 0.84f;
            } else if (mode == 3) {
                bias = 16.0f; floorLod = 7.5f; ceilLod = 8.4f; ratio = 0.88f; lockBlockCeiling = true;
            } else if (mode >= 4) {
                bias = 116.0f; floorLod = 8.5f; ceilLod = 9.2f; ratio = 0.90f; lockBlockCeiling = true;
            }
            mod.mipLodBias = bias;
            if (lockBlockCeiling) {
                if (mod.maxLod >= ceilLod) {
                    mod.minLod = floorLod;
                    mod.maxLod = ceilLod;
                } else {
                    float origMax = mod.maxLod;
                    mod.minLod = origMax * (ratio - 0.05f);
                    mod.maxLod = origMax * ratio;
                    if (mod.minLod > mod.maxLod) mod.minLod = mod.maxLod;
                }
            } else {
                mod.minLod = (mod.maxLod >= floorLod) ? floorLod : (mod.maxLod * ratio);
            }
            mod.anisotropyEnable = VK_FALSE;
            mod.maxAnisotropy = 1.0f;
            mod.magFilter = 0;
            mod.minFilter = 0;
            mod.mipmapMode = 0;
        }
    }
    VkResult res = nextCreate(device, &mod, pAllocator, pSampler);
    if (res != VK_SUCCESS && mod.mipLodBias > 15.0f) {

        mod.mipLodBias = 15.0f;
        res = nextCreate(device, &mod, pAllocator, pSampler);
    }
    return res;
}

static bool isUnitySkyboxPipeline(const VkGraphicsPipelineCreateInfo& ci) {
    if (!ci.pDepthStencilState || !ci.pColorBlendState || !ci.pRasterizationState) return false;
    const auto& ds = *ci.pDepthStencilState;
    if (ds.depthTestEnable != VK_TRUE || ds.depthWriteEnable != VK_FALSE || ds.stencilTestEnable != VK_FALSE) {
        return false;
    }
    if (ds.depthCompareOp != 3 && ds.depthCompareOp != 6) {
        return false;
    }
    const auto& rs = *ci.pRasterizationState;
    if (rs.rasterizerDiscardEnable != VK_FALSE) return false;

    if (rs.cullMode != 0u && rs.cullMode != 1u) return false;

    const auto& cb = *ci.pColorBlendState;
    if (cb.attachmentCount != 1u || !cb.pAttachments) return false;
    const auto& att = cb.pAttachments[0];
    if (att.blendEnable != VK_FALSE) return false;
    if ((att.colorWriteMask & 0x7u) != 0x7u) return false;
    return true;
}

static VkResult tp_vkCreateGraphicsPipelines(
        VkDevice device,
        VkPipelineCache pipelineCache,
        uint32_t createInfoCount,
        const VkGraphicsPipelineCreateInfo* pCreateInfos,
        const void* pAllocator,
        VkPipeline* pPipelines) {
    PFN_vkCreateGraphicsPipelines nextCreate = nullptr;
    {
        std::lock_guard<std::mutex> lk(g_mu);
        auto it = g_devMap.find(dispatchKey(device));
        if (it != g_devMap.end()) nextCreate = it->second.createGraphicsPipelines;
    }
    if (!nextCreate) return VK_ERROR_INITIALIZATION_FAILED;
    if (!g_blackSkyEnabled.load(std::memory_order_relaxed) || !pCreateInfos || createInfoCount == 0u || createInfoCount > 256u) {
        return nextCreate(device, pipelineCache, createInfoCount, pCreateInfos, pAllocator, pPipelines);
    }

    bool anySky = false;
    for (uint32_t i = 0; i < createInfoCount; ++i) {
        if (isUnitySkyboxPipeline(pCreateInfos[i])) {
            anySky = true;
            break;
        }
    }
    if (!anySky) {
        return nextCreate(device, pipelineCache, createInfoCount, pCreateInfos, pAllocator, pPipelines);
    }

    std::vector<VkGraphicsPipelineCreateInfo> modInfos(pCreateInfos, pCreateInfos + createInfoCount);
    std::vector<VkPipelineColorBlendStateCreateInfo> modBlends;
    std::vector<VkPipelineColorBlendAttachmentState> modAtts;
    modBlends.reserve(createInfoCount);
    modAtts.reserve(createInfoCount);

    for (uint32_t i = 0; i < createInfoCount; ++i) {
        if (isUnitySkyboxPipeline(modInfos[i])) {
            VkPipelineColorBlendAttachmentState blackAtt = modInfos[i].pColorBlendState->pAttachments[0];
            blackAtt.blendEnable = VK_TRUE;
            blackAtt.srcColorBlendFactor = 0;
            blackAtt.dstColorBlendFactor = 0;
            blackAtt.colorBlendOp = 0;
            blackAtt.srcAlphaBlendFactor = 1;
            blackAtt.dstAlphaBlendFactor = 0;
            blackAtt.alphaBlendOp = 0;
            blackAtt.colorWriteMask = 0xFu;
            modAtts.push_back(blackAtt);

            VkPipelineColorBlendStateCreateInfo blendCopy = *modInfos[i].pColorBlendState;
            blendCopy.logicOpEnable = VK_FALSE;
            blendCopy.attachmentCount = 1u;
            blendCopy.pAttachments = &modAtts.back();
            modBlends.push_back(blendCopy);
            modInfos[i].pColorBlendState = &modBlends.back();
        }
    }

    return nextCreate(device, pipelineCache, createInfoCount, modInfos.data(), pAllocator, pPipelines);
}

static VkResult fillLayerProps(uint32_t* pPropertyCount, VkLayerProperties* pProperties) {
    if (!pPropertyCount) return VK_SUCCESS;
    const auto& profiles = getLayerProfiles();
    const uint32_t total = static_cast<uint32_t>(profiles.size());
    if (!pProperties) {
        *pPropertyCount = total;
        return VK_SUCCESS;
    }
    uint32_t toWrite = (*pPropertyCount < total) ? *pPropertyCount : total;
    for (uint32_t i = 0; i < toWrite; ++i) {
        std::memset(&pProperties[i], 0, sizeof(VkLayerProperties));
        std::strncpy(pProperties[i].layerName, profiles[i].name.c_str(), VK_MAX_EXTENSION_NAME_SIZE - 1);
        std::strncpy(pProperties[i].description, profiles[i].desc.c_str(), VK_MAX_DESCRIPTION_SIZE - 1);
        pProperties[i].specVersion = (1u << 22) | (1u << 12);
        pProperties[i].implementationVersion = 4;
    }
    bool incomplete = (*pPropertyCount < total);
    *pPropertyCount = toWrite;
    return incomplete ? VK_INCOMPLETE : VK_SUCCESS;
}

}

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
    if (findLayerProfile(pLayerName) != nullptr) {
        if (pPropertyCount) *pPropertyCount = 0;
        return VK_SUCCESS;
    }
    return VK_ERROR_INITIALIZATION_FAILED;
}

__attribute__((visibility("default")))
VkResult vkEnumerateDeviceExtensionProperties(VkPhysicalDevice, const char* pLayerName, uint32_t* pPropertyCount, VkExtensionProperties*) {
    if (findLayerProfile(pLayerName) != nullptr) {
        if (pPropertyCount) *pPropertyCount = 0;
        return VK_SUCCESS;
    }
    return VK_ERROR_INITIALIZATION_FAILED;
}

__attribute__((visibility("default")))
PFN_vkVoidFunction vkGetDeviceProcAddr(VkDevice device, const char* pName) {
    if (!pName) return nullptr;
    if (std::strcmp(pName, SO2_OBF("vkGetDeviceProcAddr").c_str()) == 0) return reinterpret_cast<PFN_vkVoidFunction>(&vkGetDeviceProcAddr);
    if (std::strcmp(pName, SO2_OBF("vkDestroyDevice").c_str()) == 0) return reinterpret_cast<PFN_vkVoidFunction>(&tp_vkDestroyDevice);
    if (std::strcmp(pName, SO2_OBF("vkCreateSampler").c_str()) == 0) return reinterpret_cast<PFN_vkVoidFunction>(&tp_vkCreateSampler);
    if (std::strcmp(pName, SO2_OBF("vkCreateGraphicsPipelines").c_str()) == 0) return reinterpret_cast<PFN_vkVoidFunction>(&tp_vkCreateGraphicsPipelines);
    if (std::strcmp(pName, SO2_OBF("vkEnumerateDeviceLayerProperties").c_str()) == 0) return reinterpret_cast<PFN_vkVoidFunction>(&vkEnumerateDeviceLayerProperties);
    if (std::strcmp(pName, SO2_OBF("vkEnumerateDeviceExtensionProperties").c_str()) == 0) return reinterpret_cast<PFN_vkVoidFunction>(&vkEnumerateDeviceExtensionProperties);

    PFN_vkGetDeviceProcAddr nextGdpa = nullptr;
    {
        std::lock_guard<std::mutex> lk(g_mu);
        auto it = g_devMap.find(dispatchKey(device));
        if (it != g_devMap.end()) nextGdpa = it->second.getDeviceProcAddr;
    }
    return nextGdpa ? nextGdpa(device, pName) : nullptr;
}

__attribute__((visibility("default")))
PFN_vkVoidFunction vkGetInstanceProcAddr(VkInstance instance, const char* pName) {
    if (!pName) return nullptr;
    if (std::strcmp(pName, SO2_OBF("vkGetInstanceProcAddr").c_str()) == 0) return reinterpret_cast<PFN_vkVoidFunction>(&vkGetInstanceProcAddr);
    if (std::strcmp(pName, SO2_OBF("vkGetDeviceProcAddr").c_str()) == 0) return reinterpret_cast<PFN_vkVoidFunction>(&vkGetDeviceProcAddr);
    if (std::strcmp(pName, SO2_OBF("vkCreateInstance").c_str()) == 0) return reinterpret_cast<PFN_vkVoidFunction>(&tp_vkCreateInstance);
    if (std::strcmp(pName, SO2_OBF("vkDestroyInstance").c_str()) == 0) return reinterpret_cast<PFN_vkVoidFunction>(&tp_vkDestroyInstance);
    if (std::strcmp(pName, SO2_OBF("vkCreateDevice").c_str()) == 0) return reinterpret_cast<PFN_vkVoidFunction>(&tp_vkCreateDevice);
    if (std::strcmp(pName, SO2_OBF("vkDestroyDevice").c_str()) == 0) return reinterpret_cast<PFN_vkVoidFunction>(&tp_vkDestroyDevice);
    if (std::strcmp(pName, SO2_OBF("vkCreateSampler").c_str()) == 0) return reinterpret_cast<PFN_vkVoidFunction>(&tp_vkCreateSampler);
    if (std::strcmp(pName, SO2_OBF("vkCreateGraphicsPipelines").c_str()) == 0) return reinterpret_cast<PFN_vkVoidFunction>(&tp_vkCreateGraphicsPipelines);
    if (std::strcmp(pName, SO2_OBF("vkEnumerateInstanceLayerProperties").c_str()) == 0) return reinterpret_cast<PFN_vkVoidFunction>(&vkEnumerateInstanceLayerProperties);
    if (std::strcmp(pName, SO2_OBF("vkEnumerateDeviceLayerProperties").c_str()) == 0) return reinterpret_cast<PFN_vkVoidFunction>(&vkEnumerateDeviceLayerProperties);
    if (std::strcmp(pName, SO2_OBF("vkEnumerateInstanceExtensionProperties").c_str()) == 0) return reinterpret_cast<PFN_vkVoidFunction>(&vkEnumerateInstanceExtensionProperties);
    if (std::strcmp(pName, SO2_OBF("vkEnumerateDeviceExtensionProperties").c_str()) == 0) return reinterpret_cast<PFN_vkVoidFunction>(&vkEnumerateDeviceExtensionProperties);

    PFN_vkGetInstanceProcAddr nextGipa = nullptr;
    {
        std::lock_guard<std::mutex> lk(g_mu);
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
