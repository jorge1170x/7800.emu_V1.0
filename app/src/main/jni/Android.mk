LOCAL_PATH := $(call my-dir)
FRONT := $(LOCAL_PATH)

include $(CLEAR_VARS)
LOCAL_PATH := $(FRONT)
LOCAL_MODULE := frontend
LOCAL_SRC_FILES := frontend.c
LOCAL_LDLIBS := -ljnigraphics -ldl -llog
include $(BUILD_SHARED_LIBRARY)

# ProSystem core (builds libretro.so), cloned into <project>/core
include $(FRONT)/../../../../core/jni/Android.mk
