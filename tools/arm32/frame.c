#define VK_USE_PLATFORM_XLIB_KHR
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>
#include <vulkan/vulkan.h>
#define check(call)                                                                                        \
    do {                                                                                                   \
        int r = (call);                                                                                    \
        printf("%s = %d\n", #call, r);                                                                     \
        if (r < 0)                                                                                         \
            exit(2);                                                                                       \
    } while (0)
void run(void) {
    setbuf(stdout, NULL);
    puts("guest entry");
    XInitThreads();
    Display *d = XOpenDisplay(":0");
    if (!d)
        exit(5);
    Window w = XCreateSimpleWindow(d, XDefaultRootWindow(d), 160, 90, 960, 540, 0, 0, 0x103055);
    XSelectInput(d, w, ButtonPressMask | ButtonReleaseMask | PointerMotionMask | ButtonMotionMask |
                         KeyPressMask | KeyReleaseMask);
    XMapWindow(d, w);
    XSetInputFocus(d, w, RevertToParent, CurrentTime);
    XSync(d, 0);
    puts("display ready");
    uint32_t n = 128;
    VkExtensionProperties props[128];
    check(vkEnumerateInstanceExtensionProperties(NULL, &n, props));
    int xlib = 0;
    for (unsigned i = 0; i < n; i++) {
        puts(props[i].extensionName);
        if (!strcmp(props[i].extensionName, "VK_KHR_xlib_surface"))
            xlib = 1;
    }
    const char *ext[] = {"VK_KHR_surface", "VK_KHR_xlib_surface"};
    VkApplicationInfo app = {.sType = VK_STRUCTURE_TYPE_APPLICATION_INFO,
                             .pApplicationName = "display",
                             .apiVersion = VK_API_VERSION_1_1};
    VkInstanceCreateInfo ic = {.sType = VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO,
                               .pApplicationInfo = &app,
                               .enabledExtensionCount = xlib ? 2 : 1,
                               .ppEnabledExtensionNames = ext};
    VkInstance instance;
    check(vkCreateInstance(&ic, 0, &instance));
    VkPhysicalDevice physical[4];
    n = 4;
    check(vkEnumeratePhysicalDevices(instance, &n, physical));
    if (!n)
        exit(3);
    VkPhysicalDeviceProperties p;
    vkGetPhysicalDeviceProperties(physical[0], &p);
    printf("device %s\n", p.deviceName);
    float priority = 1;
    VkDeviceQueueCreateInfo qc = {.sType = VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO,
                                  .queueCount = 1,
                                  .pQueuePriorities = &priority};
    const char *swap = "VK_KHR_swapchain";
    VkDeviceCreateInfo dc = {.sType = VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO,
                             .queueCreateInfoCount = 1,
                             .pQueueCreateInfos = &qc,
                             .enabledExtensionCount = 1,
                             .ppEnabledExtensionNames = &swap};
    if (!xlib)
        exit(4);
    VkXlibSurfaceCreateInfoKHR sc = {
        .sType = VK_STRUCTURE_TYPE_XLIB_SURFACE_CREATE_INFO_KHR, .dpy = d, .window = w};
    VkSurfaceKHR surface;
    check(vkCreateXlibSurfaceKHR(instance, &sc, NULL, &surface));
    VkBool32 supported = 0;
    check(vkGetPhysicalDeviceSurfaceSupportKHR(physical[0], 0, surface, &supported));
    printf("surface support %u\n", supported);
    VkSurfaceCapabilitiesKHR caps;
    check(vkGetPhysicalDeviceSurfaceCapabilitiesKHR(physical[0], surface, &caps));
    printf("extent %u %u\n", caps.currentExtent.width, caps.currentExtent.height);
    VkDevice device;
    check(vkCreateDevice(physical[0], &dc, 0, &device));
    VkPhysicalDeviceFeatures features;
    vkGetPhysicalDeviceFeatures(physical[0], &features);
    printf("api %u.%u.%u geometry %d tessellation %d\n", VK_VERSION_MAJOR(p.apiVersion),
           VK_VERSION_MINOR(p.apiVersion), VK_VERSION_PATCH(p.apiVersion), features.geometryShader,
           features.tessellationShader);
    VkSurfaceFormatKHR formats[16];
    n = 16;
    check(vkGetPhysicalDeviceSurfaceFormatsKHR(physical[0], surface, &n, formats));
    if (!n || !(caps.supportedUsageFlags & VK_IMAGE_USAGE_TRANSFER_DST_BIT))
        exit(7);
    VkSwapchainCreateInfoKHR ci = {.sType = VK_STRUCTURE_TYPE_SWAPCHAIN_CREATE_INFO_KHR,
                                   .surface = surface,
                                   .minImageCount = caps.minImageCount,
                                   .imageFormat = formats[0].format,
                                   .imageColorSpace = formats[0].colorSpace,
                                   .imageExtent = caps.currentExtent,
                                   .imageArrayLayers = 1,
                                   .imageUsage = VK_IMAGE_USAGE_TRANSFER_DST_BIT,
                                   .preTransform = caps.currentTransform,
                                   .compositeAlpha = VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR,
                                   .presentMode = VK_PRESENT_MODE_FIFO_KHR,
                                   .clipped = 1};
    VkSwapchainKHR chain;
    check(vkCreateSwapchainKHR(device, &ci, NULL, &chain));
    VkImage images[16];
    n = 16;
    check(vkGetSwapchainImagesKHR(device, chain, &n, images));
    if (n > 16 || n < caps.minImageCount)
        exit(8);
    VkFenceCreateInfo fi = {.sType = VK_STRUCTURE_TYPE_FENCE_CREATE_INFO};
    VkFence fence;
    check(vkCreateFence(device, &fi, NULL, &fence));
    uint32_t index;
    check(vkAcquireNextImageKHR(device, chain, UINT64_MAX, 0, fence, &index));
    check(vkWaitForFences(device, 1, &fence, 1, UINT64_MAX));
    VkCommandPoolCreateInfo pi = {.sType = VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO};
    VkCommandPool pool;
    check(vkCreateCommandPool(device, &pi, NULL, &pool));
    VkCommandBufferAllocateInfo ai = {.sType = VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO,
                                      .commandPool = pool,
                                      .commandBufferCount = 1};
    VkCommandBuffer cmd;
    check(vkAllocateCommandBuffers(device, &ai, &cmd));
    VkCommandBufferBeginInfo bi = {.sType = VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO};
    check(vkBeginCommandBuffer(cmd, &bi));
    if (index >= n)
        exit(9);
    VkImageMemoryBarrier barrier = {.sType = VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER,
                                    .dstAccessMask = VK_ACCESS_TRANSFER_WRITE_BIT,
                                    .newLayout = VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                                    .image = images[index],
                                    .subresourceRange = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1}};
    vkCmdPipelineBarrier(cmd, VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT, 0, 0, NULL,
                         0, NULL, 1, &barrier);
    VkClearColorValue color = {.float32 = {0.08, 0.8, 0.4, 1}};
    vkCmdClearColorImage(cmd, images[index], barrier.newLayout, &color, 1, &barrier.subresourceRange);
    barrier.srcAccessMask = barrier.dstAccessMask;
    barrier.dstAccessMask = 0;
    barrier.oldLayout = barrier.newLayout;
    barrier.newLayout = VK_IMAGE_LAYOUT_PRESENT_SRC_KHR;
    vkCmdPipelineBarrier(cmd, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT, 0, 0,
                         NULL, 0, NULL, 1, &barrier);
    check(vkEndCommandBuffer(cmd));
    VkQueue queue;
    vkGetDeviceQueue(device, 0, 0, &queue);
    VkSubmitInfo submit = {
        .sType = VK_STRUCTURE_TYPE_SUBMIT_INFO, .commandBufferCount = 1, .pCommandBuffers = &cmd};
    check(vkQueueSubmit(queue, 1, &submit, 0));
    check(vkQueueWaitIdle(queue));
    VkPresentInfoKHR present = {.sType = VK_STRUCTURE_TYPE_PRESENT_INFO_KHR,
                                .swapchainCount = 1,
                                .pSwapchains = &chain,
                                .pImageIndices = &index};
    check(vkQueuePresentKHR(queue, &present));
    check(vkQueueWaitIdle(queue));
    XSync(d, 0);
    puts("presented");
    for (int i = 0; i < 360; ++i) {
        while (XPending(d)) {
            XEvent event;
            XNextEvent(d, &event);
            if (event.type == ButtonPress || event.type == ButtonRelease)
                printf("button %u %s %d %d\n", event.xbutton.button,
                       event.type == ButtonPress ? "down" : "up", event.xbutton.x, event.xbutton.y);
            if (event.type == MotionNotify && (event.xmotion.state & Button1Mask))
                printf("drag %d %d\n", event.xmotion.x, event.xmotion.y);
            if (event.type == KeyPress || event.type == KeyRelease)
                printf("key %u %s\n", event.xkey.keycode, event.type == KeyPress ? "down" : "up");
        }
        usleep(50000);
    }
    vkDestroyCommandPool(device, pool, NULL);
    vkDestroyFence(device, fence, NULL);
    vkDestroySwapchainKHR(device, chain, NULL);

    vkDestroySurfaceKHR(instance, surface, 0);
    vkDestroyDevice(device, NULL);
    vkDestroyInstance(instance, NULL);
    exit(supported ? 0 : 6);
}
__asm__(".globl _start\n_start:\n call run\n");
