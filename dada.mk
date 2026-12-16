# SPDX-License-Identifier: Apache-2.0
# Xiaomi 15 CN: build the framework-side images against the original sun vendor.
TARGET_BOARD_PLATFORM := sun
TARGET_PROVIDES_POWERHAL := true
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

# The stock vendor supplies the NFC HAL and its vendor extension.
PRODUCT_SOURCE_ROOT_DIRS += \
    -vendor/nxp/opensource/halimpl \
    -vendor/nxp/opensource/libnfc_halimpl_extn

PRODUCT_PACKAGES += WifiResDada
PRODUCT_PACKAGES += FrameworkResDada
PRODUCT_PACKAGES += SystemUIResDada
PRODUCT_PACKAGES += SettingsResDada XiaomiParts

# Use the system clients only; the retained vendor runs the perf HAL.
QCOM_COMMON_PATH := device/qcom/common
include $(QCOM_COMMON_PATH)/system/perf/qti-perf.mk
# The system-side workload classifier needs the platform library from the omitted vendor makefile.
PRODUCT_PACKAGES += libtflite

PRODUCT_PACKAGES += dual-ambient-light brightness-memory wake-gestures
PRODUCT_SYSTEM_SERVER_JARS_EXTRA += \
    system_ext:dual-ambient-light \
    system_ext:brightness-memory \
    system_ext:wake-gestures

PRODUCT_COPY_FILES += \
    device/xiaomi/dada/display/dual_ambient_light.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/displayconfig/dual_ambient_light.xml \
    device/xiaomi/dada/display/brightness_memory.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/displayconfig/brightness_memory.xml \
    device/xiaomi/dada/display/panel.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/displayconfig/display_id_4630946682710401939.xml \
    device/xiaomi/dada/display/panel.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/displayconfig/display_id_4630947212918452371.xml

# Use the retained sun profiles rather than the generic V1_0 profile set.
PRODUCT_PRODUCT_PROPERTIES += media.settings.xml=/vendor/etc/media_profiles_sun.xml

# The retained vendor enables LE profiles but not classic headset services.
PRODUCT_PRODUCT_PROPERTIES += \
    bluetooth.profile.a2dp.source.enabled=true \
    bluetooth.profile.avrcp.target.enabled=true \
    bluetooth.profile.hfp.ag.enabled=true \
    ro.bluetooth.leaudio_offload.supported=true

# QTI audioserver registers the AIDL parameter adapter from system_ext.
PRODUCT_PACKAGES += libaudiohalvendorextn
PRODUCT_SYSTEM_EXT_PROPERTIES += ro.audio.ihaladaptervendorextension_enabled=true

# The CN ODM audio policy uses extensions absent in the AOSP AIDL converters.
PRODUCT_COPY_FILES += \
    device/xiaomi/dada/audio/policy.rc:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/init/audio-policy.rc \
    device/xiaomi/dada/audio/audio_module_config_primary.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/audio-policy/audio_module_config_primary.xml \
    device/xiaomi/dada/audio/audio_policy_engine_product_strategies_mi.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/audio-policy/audio_policy_engine_product_strategies_mi.xml \
    device/xiaomi/dada/audio/audio_policy_engine_stream_volumes_mi.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/audio-policy/audio_policy_engine_stream_volumes_mi.xml

# The stock vendor exposes IImsRadio and IQcRilAudio for each slot.
# QtiTelephony forwards the modem's voice session parameters to AudioManager.
PRODUCT_SOONG_NAMESPACES += vendor/qcom/common/system/telephony
PRODUCT_PACKAGES += ims TelephonyResDada CarrierConfigResDada
PRODUCT_PACKAGES += QtiTelephony qcrilhook qcrilmsgtunnel
PRODUCT_COPY_FILES += \
    device/xiaomi/dada/ims/permissions.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/permissions/privapp-permissions-ims.xml \
    vendor/qcom/common/system/telephony/proprietary/system_ext/etc/permissions/qcrilhook.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/permissions/qcrilhook.xml \
    vendor/qcom/common/system/telephony/proprietary/system_ext/lib64/libSurfaceUtil_jni.so:$(TARGET_COPY_OUT_SYSTEM_EXT)/lib64/libSurfaceUtil_jni.so
