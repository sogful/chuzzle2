typedef void *handle;
typedef handle (*lookup)(handle, const char *);
typedef struct link {
    struct link *next;
    lookup resolve, device;
} link;
typedef struct chain {
    int type;
    struct chain *next;
    int function;
    link *layer;
} chain;
extern int strcmp(const char *, const char *);
static lookup getinstance, getdevice;
static handle instance;
static int (*submit)(handle, unsigned, handle, handle), (*idle)(handle);
static int waitsubmit(handle queue, unsigned count, handle data, handle fence) {
    int result = submit(queue, count, data, fence);
    if (!result) result = idle(queue);
    return result;
}

/*//////////////////////////////////////////////////////////////////////*/

static link *advance(chain *item, int type) {
    for (item = item->next; item; item = item->next)
        if (item->type == type && !item->function && item->layer) {
            link *layer = item->layer;
            item->layer = layer->next;
            return layer;
        }
    return 0;
}

static int create(chain *item, handle allocator, handle *current) {
    link *layer = advance(item, 47);
    if (!layer) return -3;
    getinstance = layer->resolve;
    int (*next)(handle, handle, handle) = getinstance(0, "vkCreateInstance");
    if (!next) return -3;
    int result = next(item, allocator, current);
    if (!result) instance = *current;
    return result;
}

static int createdevice(handle physical, chain *item, handle allocator, handle *device) {
    link *layer = advance(item, 48);
    if (!layer) return -3;
    int (*next)(handle, handle, handle, handle) = layer->resolve(instance, "vkCreateDevice");
    getdevice = layer->device;
    if (!next) return -3;
    int result = next(physical, item, allocator, device);
    if (!result) {
        submit = getdevice(*device, "vkQueueSubmit");
        idle = getdevice(*device, "vkQueueWaitIdle");
    }
    return result;
}

/*//////////////////////////////////////////////////////////////////////*/

handle vkGetDeviceProcAddr(handle device, const char *name) {
    if (!strcmp(name, "vkQueueSubmit")) return waitsubmit;
    if (!strcmp(name, "vkGetDeviceProcAddr")) return vkGetDeviceProcAddr;
    return getdevice ? getdevice(device, name) : 0;
}

handle vkGetInstanceProcAddr(handle current, const char *name) {
    if (!strcmp(name, "vkCreateInstance")) return create;
    if (!strcmp(name, "vkCreateDevice")) return createdevice;
    if (!strcmp(name, "vkGetInstanceProcAddr")) return vkGetInstanceProcAddr;
    if (!strcmp(name, "vkGetDeviceProcAddr")) return vkGetDeviceProcAddr;
    if (!strcmp(name, "vkQueueSubmit")) return waitsubmit;
    return getinstance ? getinstance(current, name) : 0;
}
