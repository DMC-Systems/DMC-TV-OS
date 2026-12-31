// Vulkan-Teil der Laufzeit, fuer Kerne ohne OpenGL-ES-Ausgabe (Cemu). Das Bild wird per Blit in das Fenster kopiert, ohne eigene Filter.
#pragma once

struct Vk {
    static constexpr uint32_t N = 3;
    VkInstance inst = VK_NULL_HANDLE; retro_vulkan_context c{}; VkSurfaceKHR surf = VK_NULL_HANDLE; VkSwapchainKHR chain = VK_NULL_HANDLE; ANativeWindow* nw = nullptr; VkExtent2D ext{}; bool fifo = true, dirty = false, lost = false;
    std::vector<VkImage> images; std::vector<VkSemaphore> done; const retro_hw_render_context_negotiation_interface_vulkan* nego = nullptr; retro_hw_render_interface_vulkan iface{};
    VkCommandPool pool = VK_NULL_HANDLE; VkCommandBuffer cb[N]{}; VkFence fence[N]{}; VkSemaphore got[N]{}; uint32_t idx = 0; std::recursive_mutex q; int waiting = 0;
    retro_vulkan_image img{}; bool has = false; std::vector<VkSemaphore> waits; std::vector<VkCommandBuffer> extra; VkSemaphore signal = VK_NULL_HANDLE; uint32_t srcFamily = VK_QUEUE_FAMILY_IGNORED;

    static Vk* of(void* h) { return static_cast<Vk*>(h); }
    static bool ok(VkResult r, const char* w) { if (r >= 0) return true; LOGE("Vulkan %s: %d", w, r); return false; }
    static VkInstance wrapInstance(void*, const VkInstanceCreateInfo* i) {
        // Fensterausgabe gehoert der Laufzeit, der Kern kennt diese Erweiterungen nicht.
        std::vector<const char*> e(i->ppEnabledExtensionNames, i->ppEnabledExtensionNames + i->enabledExtensionCount); for (const char* x : {VK_KHR_SURFACE_EXTENSION_NAME, VK_KHR_ANDROID_SURFACE_EXTENSION_NAME}) { bool f = false; for (auto* y : e) f |= !strcmp(x, y); if (!f) e.push_back(x); }
        VkInstanceCreateInfo n = *i; n.enabledExtensionCount = uint32_t(e.size()); n.ppEnabledExtensionNames = e.data(); VkInstance o = VK_NULL_HANDLE; ok(vkCreateInstance(&n, nullptr, &o), "Instanz"); return o;
    }
    static VkDevice wrapDevice(VkPhysicalDevice g, void*, const VkDeviceCreateInfo* i) {
        std::vector<const char*> e(i->ppEnabledExtensionNames, i->ppEnabledExtensionNames + i->enabledExtensionCount); bool f = false; for (auto* y : e) f |= !strcmp(y, VK_KHR_SWAPCHAIN_EXTENSION_NAME); if (!f) e.push_back(VK_KHR_SWAPCHAIN_EXTENSION_NAME);
        VkDeviceCreateInfo n = *i; n.enabledExtensionCount = uint32_t(e.size()); n.ppEnabledExtensionNames = e.data(); VkDevice o = VK_NULL_HANDLE; ok(vkCreateDevice(g, &n, nullptr, &o), "Geraet"); return o;
    }
    bool start(ANativeWindow* w) {
        const VkApplicationInfo* a = nego && nego->get_application_info ? nego->get_application_info() : nullptr; VkApplicationInfo def{VK_STRUCTURE_TYPE_APPLICATION_INFO, nullptr, "RetroDMC", 1, "RetroDMC", 1, VK_API_VERSION_1_1}; if (!a) a = &def;
        if (nego && nego->interface_version >= 2 && nego->create_instance) inst = nego->create_instance(vkGetInstanceProcAddr, a, wrapInstance, this);
        else { VkInstanceCreateInfo i{VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO, nullptr, 0, a, 0, nullptr, 0, nullptr}; inst = wrapInstance(this, &i); }
        if (!inst) return false;
        if (w) surface(w);
        uint32_t n = 0; vkEnumeratePhysicalDevices(inst, &n, nullptr); if (!n) { LOGE("Vulkan: keine Grafikeinheit"); return false; } std::vector<VkPhysicalDevice> g(n); vkEnumeratePhysicalDevices(inst, &n, g.data());
        VkPhysicalDeviceProperties p; vkGetPhysicalDeviceProperties(g[0], &p); LOGI("Vulkan: %s, %u.%u.%u", p.deviceName, VK_VERSION_MAJOR(p.apiVersion), VK_VERSION_MINOR(p.apiVersion), VK_VERSION_PATCH(p.apiVersion)); bool made = false; VkPhysicalDeviceFeatures feat{};
        if (nego && nego->interface_version >= 2 && nego->create_device2) made = nego->create_device2(&c, inst, g[0], surf, vkGetInstanceProcAddr, wrapDevice, this);
        if (!made && nego && nego->create_device) { const char* e[] = {VK_KHR_SWAPCHAIN_EXTENSION_NAME}; made = nego->create_device(&c, inst, g[0], surf, vkGetInstanceProcAddr, e, 1, nullptr, 0, &feat); }
        if (!made) {
            if (nego && (nego->create_device || nego->create_device2)) { LOGE("Vulkan: Der Kern lehnt diese Grafikeinheit ab"); return false; }
            uint32_t k = 0; vkGetPhysicalDeviceQueueFamilyProperties(g[0], &k, nullptr); std::vector<VkQueueFamilyProperties> f(k); vkGetPhysicalDeviceQueueFamilyProperties(g[0], &k, f.data()); uint32_t fam = 0; while (fam < k && !(f[fam].queueFlags & VK_QUEUE_GRAPHICS_BIT)) fam++; if (fam == k) return false;
            float pr = 1; VkDeviceQueueCreateInfo qi{VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO, nullptr, 0, fam, 1, &pr}; VkDeviceCreateInfo di{VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO, nullptr, 0, 1, &qi, 0, nullptr, 0, nullptr, nullptr}; c.gpu = g[0]; c.device = wrapDevice(g[0], this, &di); if (!c.device) return false;
            vkGetDeviceQueue(c.device, fam, 0, &c.queue); c.queue_family_index = c.presentation_queue_family_index = fam; c.presentation_queue = c.queue;
        }
        VkCommandPoolCreateInfo pi{VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO, nullptr, VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT, c.queue_family_index}; if (!ok(vkCreateCommandPool(c.device, &pi, nullptr, &pool), "Befehle")) return false;
        VkCommandBufferAllocateInfo ai{VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO, nullptr, pool, VK_COMMAND_BUFFER_LEVEL_PRIMARY, N}; vkAllocateCommandBuffers(c.device, &ai, cb);
        for (uint32_t i = 0; i < N; i++) { VkFenceCreateInfo f{VK_STRUCTURE_TYPE_FENCE_CREATE_INFO, nullptr, VK_FENCE_CREATE_SIGNALED_BIT}; vkCreateFence(c.device, &f, nullptr, &fence[i]); got[i] = sem(); }
        iface = {RETRO_HW_RENDER_INTERFACE_VULKAN, RETRO_HW_RENDER_INTERFACE_VULKAN_VERSION, this, inst, c.gpu, c.device, vkGetDeviceProcAddr, vkGetInstanceProcAddr, c.queue, c.queue_family_index,
            [](void* h, const retro_vulkan_image* i, uint32_t n, const VkSemaphore* s, uint32_t f) { auto* v = of(h); v->has = i != nullptr; if (i) v->img = *i; v->waits.assign(s, s + n); v->srcFamily = f; },
            [](void* h) { return of(h)->idx; }, [](void*) { return (1u << N) - 1; }, [](void* h, uint32_t n, const VkCommandBuffer* b) { of(h)->extra.assign(b, b + n); },
            [](void* h) { vkWaitForFences(of(h)->c.device, 1, &of(h)->fence[of(h)->idx], VK_TRUE, UINT64_MAX); }, [](void* h) { of(h)->q.lock(); }, [](void* h) { of(h)->q.unlock(); }, [](void* h, VkSemaphore s) { of(h)->signal = s; }};
        if (surf) swapchain(); return true;
    }
    VkSemaphore sem() { VkSemaphoreCreateInfo i{VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO, nullptr, 0}; VkSemaphore s = VK_NULL_HANDLE; vkCreateSemaphore(c.device, &i, nullptr, &s); return s; }
    void surface(ANativeWindow* w) { nw = w; VkAndroidSurfaceCreateInfoKHR i{VK_STRUCTURE_TYPE_ANDROID_SURFACE_CREATE_INFO_KHR, nullptr, 0, w}; ok(vkCreateAndroidSurfaceKHR(inst, &i, nullptr, &surf), "Fenster"); }
    void drop() { if (c.device) { std::lock_guard<std::recursive_mutex> g(q); vkDeviceWaitIdle(c.device); } for (auto s : done) vkDestroySemaphore(c.device, s, nullptr); done.clear(); images.clear(); if (chain) vkDestroySwapchainKHR(c.device, chain, nullptr); chain = VK_NULL_HANDLE; }
    /** Neues oder verschwundenes Fenster, etwa beim Wechsel ins Dock. Das alte ANativeWindow gehoert danach wieder dem Aufrufer. */
    void window(ANativeWindow* w) { drop(); if (surf) vkDestroySurfaceKHR(inst, surf, nullptr); surf = VK_NULL_HANDLE; nw = nullptr; if (w) { surface(w); swapchain(); } }
    void swapchain() {
        drop(); dirty = false; VkBool32 can = VK_FALSE; if (!surf || vkGetPhysicalDeviceSurfaceSupportKHR(c.gpu, c.presentation_queue_family_index, surf, &can) || !can) { LOGE("Vulkan: Ausgabe ins Fenster nicht moeglich"); return; }
        VkSurfaceCapabilitiesKHR k; if (!ok(vkGetPhysicalDeviceSurfaceCapabilitiesKHR(c.gpu, surf, &k), "Fenstereigenschaften")) return; ext = k.currentExtent; if (ext.width == UINT32_MAX) ext = {uint32_t(ANativeWindow_getWidth(nw)), uint32_t(ANativeWindow_getHeight(nw))}; if (!ext.width || !ext.height) return;
        uint32_t n = 0; vkGetPhysicalDeviceSurfaceFormatsKHR(c.gpu, surf, &n, nullptr); std::vector<VkSurfaceFormatKHR> f(n); vkGetPhysicalDeviceSurfaceFormatsKHR(c.gpu, surf, &n, f.data()); if (f.empty()) return; VkSurfaceFormatKHR u = f[0]; for (auto& x : f) if (x.format == VK_FORMAT_R8G8B8A8_UNORM || x.format == VK_FORMAT_B8G8R8A8_UNORM) { u = x; break; }
        VkPresentModeKHR mode = VK_PRESENT_MODE_FIFO_KHR; if (!fifo) { vkGetPhysicalDeviceSurfacePresentModesKHR(c.gpu, surf, &n, nullptr); std::vector<VkPresentModeKHR> m(n); vkGetPhysicalDeviceSurfacePresentModesKHR(c.gpu, surf, &n, m.data()); for (auto x : m) if (x == VK_PRESENT_MODE_MAILBOX_KHR) mode = x; }
        uint32_t cnt = std::max(3u, k.minImageCount); if (k.maxImageCount) cnt = std::min(cnt, k.maxImageCount); uint32_t fam[] = {c.queue_family_index, c.presentation_queue_family_index}; bool two = fam[0] != fam[1];
        VkCompositeAlphaFlagBitsKHR al = k.supportedCompositeAlpha & VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR ? VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR : VK_COMPOSITE_ALPHA_INHERIT_BIT_KHR;
        VkSwapchainCreateInfoKHR i{VK_STRUCTURE_TYPE_SWAPCHAIN_CREATE_INFO_KHR, nullptr, 0, surf, cnt, u.format, u.colorSpace, ext, 1, VK_IMAGE_USAGE_TRANSFER_DST_BIT | VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT, two ? VK_SHARING_MODE_CONCURRENT : VK_SHARING_MODE_EXCLUSIVE, two ? 2u : 0u, two ? fam : nullptr,
            k.supportedTransforms & VK_SURFACE_TRANSFORM_IDENTITY_BIT_KHR ? VK_SURFACE_TRANSFORM_IDENTITY_BIT_KHR : k.currentTransform, al, mode, VK_TRUE, VK_NULL_HANDLE};
        if (!ok(vkCreateSwapchainKHR(c.device, &i, nullptr, &chain), "Bildkette")) { chain = VK_NULL_HANDLE; return; } vkGetSwapchainImagesKHR(c.device, chain, &n, nullptr); images.resize(n); vkGetSwapchainImagesKHR(c.device, chain, &n, images.data()); for (uint32_t x = 0; x < n; x++) done.push_back(sem()); LOGI("Vulkan: Bildkette %ux%u, %u Bilder", ext.width, ext.height, n);
    }
    void next() { idx = (idx + 1) % N; vkWaitForFences(c.device, 1, &fence[idx], VK_TRUE, UINT64_MAX); }
    static void barrier(VkCommandBuffer b, VkImage i, VkImageLayout o, VkImageLayout n, VkAccessFlags sa, VkAccessFlags da, uint32_t sf = VK_QUEUE_FAMILY_IGNORED, uint32_t df = VK_QUEUE_FAMILY_IGNORED, uint32_t mip = 0, uint32_t layer = 0) {
        VkImageMemoryBarrier m{VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER, nullptr, sa, da, o, n, sf, df, i, {VK_IMAGE_ASPECT_COLOR_BIT, mip, 1, layer, 1}}; vkCmdPipelineBarrier(b, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, 0, 0, nullptr, 0, nullptr, 1, &m); }
    /** Kopiert das Bild des Kerns skaliert in ein Ziel, das im Zustand TRANSFER_DST ist. */
    void blit(VkCommandBuffer b, VkImage dst, int w, int h, int x, int y, int vw, int vh) {
        auto& v = img.create_info; auto& r = v.subresourceRange; bool own = srcFamily != VK_QUEUE_FAMILY_IGNORED && srcFamily != c.queue_family_index; bool gen = img.image_layout == VK_IMAGE_LAYOUT_GENERAL && !own; VkImageLayout l = gen ? VK_IMAGE_LAYOUT_GENERAL : VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL;
        if (!gen) barrier(b, v.image, img.image_layout, l, VK_ACCESS_MEMORY_WRITE_BIT, VK_ACCESS_TRANSFER_READ_BIT, own ? srcFamily : VK_QUEUE_FAMILY_IGNORED, own ? c.queue_family_index : VK_QUEUE_FAMILY_IGNORED, r.baseMipLevel, r.baseArrayLayer);
        VkImageBlit q{{VK_IMAGE_ASPECT_COLOR_BIT, r.baseMipLevel, r.baseArrayLayer, 1}, {{0, 0, 0}, {w, h, 1}}, {VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1}, {{x, y, 0}, {x + vw, y + vh, 1}}}; vkCmdBlitImage(b, v.image, l, dst, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &q, VK_FILTER_LINEAR);
        if (!gen) barrier(b, v.image, l, img.image_layout, VK_ACCESS_TRANSFER_READ_BIT, VK_ACCESS_MEMORY_READ_BIT | VK_ACCESS_MEMORY_WRITE_BIT, own ? c.queue_family_index : VK_QUEUE_FAMILY_IGNORED, own ? srcFamily : VK_QUEUE_FAMILY_IGNORED, r.baseMipLevel, r.baseArrayLayer);
    }
    bool submit(VkCommandBuffer mine, VkSemaphore wait, VkSemaphore sig, VkFence f) {
        std::vector<VkCommandBuffer> b = extra; if (mine) b.push_back(mine); std::vector<VkSemaphore> w = waits, s; if (wait) w.push_back(wait); if (sig) s.push_back(sig); if (signal) s.push_back(signal); std::vector<VkPipelineStageFlags> st(w.size(), VK_PIPELINE_STAGE_ALL_COMMANDS_BIT); extra.clear(); waits.clear(); signal = VK_NULL_HANDLE;
        VkSubmitInfo i{VK_STRUCTURE_TYPE_SUBMIT_INFO, nullptr, uint32_t(w.size()), w.data(), st.data(), uint32_t(b.size()), b.data(), uint32_t(s.size()), s.data()}; std::lock_guard<std::recursive_mutex> g(q); VkResult r = vkQueueSubmit(c.queue, 1, &i, f); if (r == VK_ERROR_DEVICE_LOST) lost = true; return ok(r, "Auftrag");
    }
    /** Ein Bild fertigstellen. Auch ohne Fenster muessen die Auftraege des Kerns abgeschickt werden. */
    void present(int w, int h, int x, int y, int vw, int vh, bool vsync) {
        if (vsync != fifo) { fifo = vsync; dirty = true; } if (surf && (dirty || !chain)) swapchain();
        uint32_t im = 0; bool show = chain && has && w > 0 && h > 0; if (show) { VkResult r = vkAcquireNextImageKHR(c.device, chain, 200000000ull, got[idx], VK_NULL_HANDLE, &im); if (r == VK_ERROR_OUT_OF_DATE_KHR) dirty = true; if (r != VK_SUCCESS && r != VK_SUBOPTIMAL_KHR) show = false; }
        vkResetFences(c.device, 1, &fence[idx]); if (!show) { submit(VK_NULL_HANDLE, VK_NULL_HANDLE, VK_NULL_HANDLE, fence[idx]); return; }
        VkCommandBuffer b = cb[idx]; vkResetCommandBuffer(b, 0); VkCommandBufferBeginInfo bi{VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO, nullptr, VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT, nullptr}; vkBeginCommandBuffer(b, &bi);
        barrier(b, images[im], VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 0, VK_ACCESS_TRANSFER_WRITE_BIT); VkClearColorValue black{{0, 0, 0, 1}}; VkImageSubresourceRange all{VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1}; vkCmdClearColorImage(b, images[im], VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, &black, 1, &all);
        barrier(b, images[im], VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, VK_ACCESS_TRANSFER_WRITE_BIT, VK_ACCESS_TRANSFER_WRITE_BIT); blit(b, images[im], w, h, x, y, vw, vh); barrier(b, images[im], VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, VK_IMAGE_LAYOUT_PRESENT_SRC_KHR, VK_ACCESS_TRANSFER_WRITE_BIT, 0); vkEndCommandBuffer(b);
        if (!submit(b, got[idx], done[im], fence[idx])) return; std::lock_guard<std::recursive_mutex> g(q); VkPresentInfoKHR p{VK_STRUCTURE_TYPE_PRESENT_INFO_KHR, nullptr, 1, &done[im], 1, &chain, &im, nullptr}; VkResult r = vkQueuePresentKHR(c.presentation_queue, &p); if (r == VK_ERROR_OUT_OF_DATE_KHR) dirty = true;
    }
    std::vector<uint8_t> shot(int w, int h, int ow, int oh) {
        std::vector<uint8_t> o; if (!has) return o; VkDevice d = c.device; { std::lock_guard<std::recursive_mutex> g(q); vkQueueWaitIdle(c.queue); } VkPhysicalDeviceMemoryProperties mp; vkGetPhysicalDeviceMemoryProperties(c.gpu, &mp); auto mem = [&](VkMemoryRequirements r, VkMemoryPropertyFlags f) { VkMemoryAllocateInfo i{VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO, nullptr, r.size, 0}; for (uint32_t k = 0; k < mp.memoryTypeCount; k++) if ((r.memoryTypeBits >> k & 1) && (mp.memoryTypes[k].propertyFlags & f) == f) { i.memoryTypeIndex = k; break; } VkDeviceMemory m = VK_NULL_HANDLE; vkAllocateMemory(d, &i, nullptr, &m); return m; };
        VkImage t; VkBuffer u; VkMemoryRequirements r; VkImageCreateInfo ii{VK_STRUCTURE_TYPE_IMAGE_CREATE_INFO, nullptr, 0, VK_IMAGE_TYPE_2D, VK_FORMAT_R8G8B8A8_UNORM, {uint32_t(ow), uint32_t(oh), 1}, 1, 1, VK_SAMPLE_COUNT_1_BIT, VK_IMAGE_TILING_OPTIMAL, VK_IMAGE_USAGE_TRANSFER_SRC_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT, VK_SHARING_MODE_EXCLUSIVE, 0, nullptr, VK_IMAGE_LAYOUT_UNDEFINED};
        if (!ok(vkCreateImage(d, &ii, nullptr, &t), "Foto")) return o; vkGetImageMemoryRequirements(d, t, &r); VkDeviceMemory tm = mem(r, VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT); vkBindImageMemory(d, t, tm, 0); size_t n = size_t(ow) * size_t(oh) * 4;
        VkBufferCreateInfo ub{VK_STRUCTURE_TYPE_BUFFER_CREATE_INFO, nullptr, 0, n, VK_BUFFER_USAGE_TRANSFER_DST_BIT, VK_SHARING_MODE_EXCLUSIVE, 0, nullptr}; vkCreateBuffer(d, &ub, nullptr, &u); vkGetBufferMemoryRequirements(d, u, &r); VkDeviceMemory um = mem(r, VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT); vkBindBufferMemory(d, u, um, 0);
        VkCommandBufferAllocateInfo ai{VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO, nullptr, pool, VK_COMMAND_BUFFER_LEVEL_PRIMARY, 1}; VkCommandBuffer b; vkAllocateCommandBuffers(d, &ai, &b); VkCommandBufferBeginInfo bi{VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO, nullptr, VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT, nullptr}; vkBeginCommandBuffer(b, &bi);
        barrier(b, t, VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 0, VK_ACCESS_TRANSFER_WRITE_BIT); blit(b, t, w, h, 0, 0, ow, oh); barrier(b, t, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, VK_ACCESS_TRANSFER_WRITE_BIT, VK_ACCESS_TRANSFER_READ_BIT);
        VkBufferImageCopy bc{0, 0, 0, {VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1}, {0, 0, 0}, {uint32_t(ow), uint32_t(oh), 1}}; vkCmdCopyImageToBuffer(b, t, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, u, 1, &bc); vkEndCommandBuffer(b);
        VkSubmitInfo si{VK_STRUCTURE_TYPE_SUBMIT_INFO, nullptr, 0, nullptr, nullptr, 1, &b, 0, nullptr}; { std::lock_guard<std::recursive_mutex> g(q); vkQueueSubmit(c.queue, 1, &si, VK_NULL_HANDLE); vkQueueWaitIdle(c.queue); } void* p = nullptr; if (vkMapMemory(d, um, 0, n, 0, &p) == VK_SUCCESS) { o.resize(n); size_t row = size_t(ow) * 4; for (int y = 0; y < oh; y++) memcpy(&o[size_t(y) * row], static_cast<uint8_t*>(p) + size_t(oh - 1 - y) * row, row); vkUnmapMemory(d, um); }
        vkFreeCommandBuffers(d, pool, 1, &b); vkDestroyBuffer(d, u, nullptr); vkFreeMemory(d, um, nullptr); vkDestroyImage(d, t, nullptr); vkFreeMemory(d, tm, nullptr); return o;
    }
};
