LOCAL_PATH := $(call my-dir)
include $(CLEAR_VARS)
LOCAL_MODULE := retrodmc
LOCAL_SRC_FILES := retro.cpp
LOCAL_CFLAGS := -Wall -Wextra -Wno-missing-field-initializers
LOCAL_LDLIBS := -landroid -lEGL -lGLESv3 -lvulkan -laaudio -llog -ldl
include $(BUILD_SHARED_LIBRARY)
