// SIGNALIS Android port - lets Unity use a Vulkan driver chosen by the player (Snapdragon phones only, see GameActivity.java).
// libadrenotools (BSD-2-Clause, Billy Laws) opens a second copy of Android's Vulkan loader that takes the chosen driver.
// Unity finds the loader with dlopen("libvulkan.so"), so that one call of libunity.so is pointed here. Nothing else is changed.
#include <android/log.h>
#include <adrenotools/driver.h>
#include <dlfcn.h>
#include <elf.h>
#include <jni.h>
#include <link.h>
#include <string.h>
#include <sys/mman.h>
#include <unistd.h>
#include <string>

#define LOG(...) __android_log_print(ANDROID_LOG_INFO, "PortDriver", __VA_ARGS__)

static void *vulkan;

static void *open_library(const char *name, int flags) {
    if (name) {
        const char *slash = strrchr(name, '/');
        if (!strcmp(slash ? slash + 1 : name, "libvulkan.so")) { LOG("Unity gets the chosen Vulkan"); return vulkan; }
    }
    return dlopen(name, flags);
}

struct Search { int changed; void **slot; };

/** Finds the entry for dlopen in the call table of libunity.so. */
static int visit(dl_phdr_info *info, size_t, void *data) {
    const char *n = info->dlpi_name ? strrchr(info->dlpi_name, '/') : nullptr;
    if (!n || strcmp(n, "/libunity.so")) return 0;
    const ElfW(Dyn) *dyn = nullptr;
    for (int i = 0; i < info->dlpi_phnum; i++) if (info->dlpi_phdr[i].p_type == PT_DYNAMIC) dyn = reinterpret_cast<const ElfW(Dyn) *>(info->dlpi_addr + info->dlpi_phdr[i].p_vaddr);
    if (!dyn) return 1;
    const ElfW(Sym) *symbols = nullptr; const char *names = nullptr; const ElfW(Rela) *rela = nullptr; size_t size = 0;
    for (; dyn->d_tag != DT_NULL; dyn++) {
        if (dyn->d_tag == DT_SYMTAB) symbols = reinterpret_cast<const ElfW(Sym) *>(info->dlpi_addr + dyn->d_un.d_ptr);
        else if (dyn->d_tag == DT_STRTAB) names = reinterpret_cast<const char *>(info->dlpi_addr + dyn->d_un.d_ptr);
        else if (dyn->d_tag == DT_JMPREL) rela = reinterpret_cast<const ElfW(Rela) *>(info->dlpi_addr + dyn->d_un.d_ptr);
        else if (dyn->d_tag == DT_PLTRELSZ) size = dyn->d_un.d_val;
    }
    if (!symbols || !names || !rela) return 1;
    const uintptr_t page = static_cast<uintptr_t>(sysconf(_SC_PAGESIZE));
    for (size_t i = 0; i < size / sizeof(ElfW(Rela)); i++) {
        if (ELF64_R_TYPE(rela[i].r_info) != R_AARCH64_JUMP_SLOT || strcmp(names + symbols[ELF64_R_SYM(rela[i].r_info)].st_name, "dlopen")) continue;
        void **slot = reinterpret_cast<void **>(info->dlpi_addr + rela[i].r_offset);
        // stays writable: the same page holds other entries that the linker may still fill in
        if (mprotect(reinterpret_cast<void *>(reinterpret_cast<uintptr_t>(slot) & ~(page - 1)), page, PROT_READ | PROT_WRITE)) { LOG("mprotect failed"); return 1; }
        *slot = reinterpret_cast<void *>(&open_library);
        static_cast<Search *>(data)->changed++;
        static_cast<Search *>(data)->slot = slot;
    }
    return 1;
}

/** l: the app's library folder. d and n: the driver, or both empty to send the phone's own driver the same way (a test). */
static Search use(const std::string &l, const std::string &d, const std::string &n) {
    const bool own = !n.empty();
    Search s{0, nullptr};
    vulkan = adrenotools_open_libvulkan(RTLD_NOW, own ? ADRENOTOOLS_DRIVER_CUSTOM : 0, nullptr, l.c_str(), own ? d.c_str() : nullptr, own ? n.c_str() : nullptr, nullptr, nullptr);
    if (!vulkan) { const char *e = dlerror(); LOG("the Vulkan loader could not be opened: %s", e ? e : "?"); return s; }
    if (!dlopen((l + "/libunity.so").c_str(), RTLD_NOW)) { const char *e = dlerror(); LOG("libunity.so: %s", e ? e : "?"); return s; }
    dl_iterate_phdr(visit, &s);
    LOG("driver %s, %d call changed", own ? n.c_str() : "of the phone", s.changed);
    return s;
}

extern "C" JNIEXPORT jboolean JNICALL Java_local_signalisport_launcher_GameActivity_useDriver(JNIEnv *env, jclass, jstring libs, jstring dir, jstring name) {
    auto text = [env](jstring s) { std::string t; if (s) { const char *c = env->GetStringUTFChars(s, nullptr); t = c; env->ReleaseStringUTFChars(s, c); } return t; };
    return use(text(libs), text(dir), text(name)).changed == 1 ? JNI_TRUE : JNI_FALSE;
}

#ifdef PORTDRIVER_TEST
// build.sh <out> test: a small program for adb shell. It never starts the game.
#include <stdio.h>
#include <vulkan/vulkan.h>
int main(int c, char **a) {
    Search s = use(a[1], c > 3 ? a[2] : "", c > 3 ? a[3] : "");
    printf("loader %p, calls changed %d\n", vulkan, s.changed);
    if (s.changed != 1) return 1;
    void *v = reinterpret_cast<void *(*)(const char *, int)>(*s.slot)("libvulkan.so", RTLD_NOW), *m = reinterpret_cast<void *(*)(const char *, int)>(*s.slot)("libm.so", RTLD_NOW);
    printf("Unity gets our loader %d, other libraries still open %d\n", v == vulkan, m != nullptr && m != vulkan);
    auto get = reinterpret_cast<PFN_vkGetInstanceProcAddr>(dlsym(v, "vkGetInstanceProcAddr"));
    VkInstanceCreateInfo i{VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO}; VkInstance in; 
    int e = reinterpret_cast<PFN_vkCreateInstance>(get(nullptr, "vkCreateInstance"))(&i, nullptr, &in);
    if (e) { printf("vkCreateInstance %d\n", e); return 1; }
    uint32_t n = 1; VkPhysicalDevice p; reinterpret_cast<PFN_vkEnumeratePhysicalDevices>(get(in, "vkEnumeratePhysicalDevices"))(in, &n, &p);
    if (!n) { printf("no device\n"); return 1; }
    VkPhysicalDeviceProperties q; reinterpret_cast<PFN_vkGetPhysicalDeviceProperties>(get(in, "vkGetPhysicalDeviceProperties"))(p, &q);
    printf("graphics: %s, driver %x\n", q.deviceName, q.driverVersion);
    return 0;
}
#endif
