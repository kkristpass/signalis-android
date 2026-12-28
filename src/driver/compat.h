// android_get_device_api_level is missing in the headers of Unity's old NDK (r19)
#pragma once
#ifdef __cplusplus
#include <stdlib.h>
#include <sys/syscall.h>
#include <sys/system_properties.h>
static inline int android_get_device_api_level() { char v[PROP_VALUE_MAX] = {}; return __system_property_get("ro.build.version.sdk", v) > 0 ? atoi(v) : -1; }
#endif
