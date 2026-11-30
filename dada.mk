# SPDX-License-Identifier: Apache-2.0
# Xiaomi 15 CN: build the framework-side images against the original sun vendor.
TARGET_BOARD_PLATFORM := sun
IS_OFFICIAL := false

$(call inherit-product, $(SRC_TARGET_DIR)/product/core_64_bit_only.mk)
$(call inherit-product, $(SRC_TARGET_DIR)/product/full_base_telephony.mk)
$(call inherit-product, $(SRC_TARGET_DIR)/product/virtual_ab_ota/android_t_baseline.mk)
$(call inherit-product, vendor/neoteric/target/product/neoteric-target.mk)

PRODUCT_NAME := dada
PRODUCT_DEVICE := dada
PRODUCT_BRAND := Xiaomi
PRODUCT_MANUFACTURER := Xiaomi
PRODUCT_MODEL := 24129PN74C
PRODUCT_CHARACTERISTICS := nosdcard
PRODUCT_SHIPPING_API_LEVEL := 35

PRODUCT_USE_DYNAMIC_PARTITIONS := true
PRODUCT_BUILD_SYSTEM_IMAGE := true
PRODUCT_BUILD_SYSTEM_EXT_IMAGE := true
PRODUCT_BUILD_PRODUCT_IMAGE := true
PRODUCT_BUILD_SUPER_PARTITION := false
PRODUCT_BUILD_SUPER_EMPTY_IMAGE := false

# Keep the stock hardware stack and boot chain together. This is an image target,
# not a target for producing a full OTA.
PRODUCT_BUILD_VENDOR_IMAGE := false
PRODUCT_BUILD_ODM_IMAGE := false
PRODUCT_BUILD_VENDOR_DLKM_IMAGE := false
PRODUCT_BUILD_SYSTEM_DLKM_IMAGE := false
PRODUCT_BUILD_BOOT_IMAGE := false
PRODUCT_BUILD_INIT_BOOT_IMAGE := false
PRODUCT_BUILD_VENDOR_BOOT_IMAGE := false
PRODUCT_BUILD_DEBUG_BOOT_IMAGE := false
PRODUCT_BUILD_DEBUG_VENDOR_BOOT_IMAGE := false
PRODUCT_BUILD_RECOVERY_IMAGE := false
PRODUCT_BUILD_RAMDISK_IMAGE := false
PRODUCT_BUILD_VBMETA_IMAGE := false
PRODUCT_BUILD_PVMFW_IMAGE := false
PRODUCT_BUILD_SYSTEM_OTHER_IMAGE := false
PRODUCT_BUILD_USERDATA_IMAGE := false
PRODUCT_BUILD_CACHE_IMAGE := false

PRODUCT_PACKAGES += WifiResDada
PRODUCT_PACKAGES += FrameworkResDada
PRODUCT_PACKAGES += SystemUIResDada

PRODUCT_COPY_FILES += \
    device/xiaomi/dada/display/panel.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/displayconfig/display_id_4630946682710401939.xml \
    device/xiaomi/dada/display/panel.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/displayconfig/display_id_4630947212918452371.xml

# Use the retained sun profiles rather than the generic V1_0 profile set.
PRODUCT_PRODUCT_PROPERTIES += media.settings.xml=/vendor/etc/media_profiles_sun.xml

# Select only the cnb MMTEL client. The stock vendor provides both IImsRadio slots.
PRODUCT_SOONG_NAMESPACES += vendor/qcom/common/system/telephony
PRODUCT_PACKAGES += ims TelephonyResDada
PRODUCT_COPY_FILES += \
    device/xiaomi/dada/ims/permissions.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/permissions/privapp-permissions-ims.xml \
    vendor/qcom/common/system/telephony/proprietary/system_ext/lib64/libSurfaceUtil_jni.so:$(TARGET_COPY_OUT_SYSTEM_EXT)/lib64/libSurfaceUtil_jni.so
