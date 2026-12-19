#define VK_USE_PLATFORM_XLIB_KHR
#include <vulkan/vulkan.h>
#include <dlfcn.h>
#include <stdlib.h>
#include <string.h>
#include <pthread.h>

typedef struct xcb_connection_t xcb_connection_t;
typedef uint32_t xcb_window_t;
typedef uint32_t xcb_visualid_t;
#include <vulkan/vulkan_xcb.h>

extern xcb_connection_t *XGetXCBConnection(Display *);

static pthread_once_t once = PTHREAD_ONCE_INIT;
static PFN_vkGetInstanceProcAddr lookup;
static PFN_vkEnumerateInstanceExtensionProperties enumerate;
static PFN_vkCreateInstance create;
static PFN_vkCreateXcbSurfaceKHR surface;
static PFN_vkGetPhysicalDeviceXcbPresentationSupportKHR support;

static void load(void) {
    void *handle = dlopen("librealvk.so.1", RTLD_NOW | RTLD_LOCAL);
    if (!handle) return;
    lookup = (PFN_vkGetInstanceProcAddr)dlsym(handle, "vkGetInstanceProcAddr");
    enumerate = (PFN_vkEnumerateInstanceExtensionProperties)dlsym(handle, "vkEnumerateInstanceExtensionProperties");
    create = (PFN_vkCreateInstance)dlsym(handle, "vkCreateInstance");
    surface = (PFN_vkCreateXcbSurfaceKHR)dlsym(handle, "vkCreateXcbSurfaceKHR");
    support = (PFN_vkGetPhysicalDeviceXcbPresentationSupportKHR)dlsym(handle, "vkGetPhysicalDeviceXcbPresentationSupportKHR");
}

/*//////////////////////////////////////////////////////////////////////*/

VkResult vkEnumerateInstanceExtensionProperties(const char *layer, uint32_t *count, VkExtensionProperties *properties) {
    pthread_once(&once, load);
    if (!enumerate) return VK_ERROR_INITIALIZATION_FAILED;
    if (layer || !surface || !support) return enumerate(layer, count, properties);
    uint32_t total = 0;
    VkResult result = enumerate(NULL, &total, NULL);
    if (result != VK_SUCCESS) return result;
    VkExtensionProperties *all = calloc((size_t)total + 1, sizeof(*all));
    if (!all) return VK_ERROR_OUT_OF_HOST_MEMORY;
    result = enumerate(NULL, &total, all);
    if (result == VK_SUCCESS) {
        int xcb = 0, xlib = 0;
        for (uint32_t i = 0; i < total; i++) {
            xcb |= !strcmp(all[i].extensionName, VK_KHR_XCB_SURFACE_EXTENSION_NAME);
            xlib |= !strcmp(all[i].extensionName, VK_KHR_XLIB_SURFACE_EXTENSION_NAME);
        }
        if (xcb && !xlib) {
            strcpy(all[total].extensionName, VK_KHR_XLIB_SURFACE_EXTENSION_NAME);
            all[total++].specVersion = VK_KHR_XLIB_SURFACE_SPEC_VERSION;
        }
        if (properties) {
            if (total > *count) {
                result = VK_INCOMPLETE;
                total = *count;
            }
            memcpy(properties, all, (size_t)total * sizeof(*all));
        }
        *count = total;
    }
    free(all);
    return result;
}

VkResult vkCreateInstance(const VkInstanceCreateInfo *info, const VkAllocationCallbacks *allocator, VkInstance *instance) {
    pthread_once(&once, load);
    if (!create) return VK_ERROR_INITIALIZATION_FAILED;
    if (!info->enabledExtensionCount) return create(info, allocator, instance);
    const char **names = calloc(info->enabledExtensionCount, sizeof(*names));
    if (!names) return VK_ERROR_OUT_OF_HOST_MEMORY;
    VkInstanceCreateInfo copy = *info;
    copy.ppEnabledExtensionNames = names;
    copy.enabledExtensionCount = 0;
    int xcb = 0;
    for (uint32_t i = 0; i < info->enabledExtensionCount; i++) {
        const char *name = info->ppEnabledExtensionNames[i];
        if (!strcmp(name, VK_KHR_XLIB_SURFACE_EXTENSION_NAME)) name = VK_KHR_XCB_SURFACE_EXTENSION_NAME;
        if (!strcmp(name, VK_KHR_XCB_SURFACE_EXTENSION_NAME)) {
            if (xcb) continue;
            xcb = 1;
        }
        names[copy.enabledExtensionCount++] = name;
    }
    VkResult result = create(&copy, allocator, instance);
    free(names);
    return result;
}

/*//////////////////////////////////////////////////////////////////////*/

VkResult vkCreateXlibSurfaceKHR(VkInstance instance, const VkXlibSurfaceCreateInfoKHR *info,
        const VkAllocationCallbacks *allocator, VkSurfaceKHR *out) {
    pthread_once(&once, load);
    if (!surface) return VK_ERROR_EXTENSION_NOT_PRESENT;
    VkXcbSurfaceCreateInfoKHR xcb = {
        .sType = VK_STRUCTURE_TYPE_XCB_SURFACE_CREATE_INFO_KHR,
        .pNext = info->pNext,
        .flags = info->flags,
        .connection = XGetXCBConnection(info->dpy),
        .window = (xcb_window_t)info->window
    };
    if (!xcb.connection) return VK_ERROR_INITIALIZATION_FAILED;
    return surface(instance, &xcb, allocator, out);
}

VkBool32 vkGetPhysicalDeviceXlibPresentationSupportKHR(VkPhysicalDevice device, uint32_t queue,
        Display *display, VisualID visual) {
    pthread_once(&once, load);
    if (!support) return VK_FALSE;
    xcb_connection_t *connection = XGetXCBConnection(display);
    return connection ? support(device, queue, connection, (xcb_visualid_t)visual) : VK_FALSE;
}

PFN_vkVoidFunction vkGetInstanceProcAddr(VkInstance instance, const char *name) {
    pthread_once(&once, load);
    if (!lookup || !name) return NULL;
    if (!strcmp(name, "vkGetInstanceProcAddr")) return (PFN_vkVoidFunction)vkGetInstanceProcAddr;
    if (!strcmp(name, "vkCreateInstance")) return (PFN_vkVoidFunction)vkCreateInstance;
    if (!strcmp(name, "vkEnumerateInstanceExtensionProperties"))
        return (PFN_vkVoidFunction)vkEnumerateInstanceExtensionProperties;
    if (instance && !strcmp(name, "vkCreateXlibSurfaceKHR"))
        return lookup(instance, "vkCreateXcbSurfaceKHR") ? (PFN_vkVoidFunction)vkCreateXlibSurfaceKHR : NULL;
    if (instance && !strcmp(name, "vkGetPhysicalDeviceXlibPresentationSupportKHR"))
        return lookup(instance, "vkGetPhysicalDeviceXcbPresentationSupportKHR")
            ? (PFN_vkVoidFunction)vkGetPhysicalDeviceXlibPresentationSupportKHR : NULL;
    return lookup(instance, name);
}

/*//////////////////////////////////////////////////////////////////////*/

#ifdef LAVAPIPE
unsigned xcb_shm_query_version(xcb_connection_t *connection) {
    return 0;
}

void *xcb_shm_query_version_reply(xcb_connection_t *connection, unsigned cookie, void **error) {
    unsigned char *reply = calloc(1, 32);
    if (reply) reply[0] = 1;
    if (error) *error = NULL;
    return reply;
}
#endif
