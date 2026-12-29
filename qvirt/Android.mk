# SPDX-License-Identifier: Apache-2.0
ifeq ($(TARGET_DEVICE),dada)
LOCAL_PATH := $(TARGET_DEVICE_DIR)/proprietary

include $(CLEAR_VARS)
LOCAL_MODULE := vendor.qti.qvirt-service_rs
LOCAL_MODULE_CLASS := EXECUTABLES
LOCAL_PRODUCT_MODULE := true
LOCAL_SRC_FILES := product/bin/vendor.qti.qvirt-service_rs
LOCAL_INIT_RC := product/etc/init/vendor.qti.qvirt-service_rs.rc
LOCAL_VINTF_FRAGMENTS := product/etc/vintf/manifest/vendor.qti.qvirt-service.xml
LOCAL_SHARED_LIBRARIES := libbinder_ndk libcutils liblog
include $(BUILD_PREBUILT)

include $(CLEAR_VARS)
LOCAL_MODULE := qcrosvm
LOCAL_MODULE_CLASS := EXECUTABLES
LOCAL_SYSTEM_EXT_MODULE := true
LOCAL_SRC_FILES := system_ext/bin/qcrosvm
LOCAL_SHARED_LIBRARIES := liblog libminijail
include $(BUILD_PREBUILT)
endif
