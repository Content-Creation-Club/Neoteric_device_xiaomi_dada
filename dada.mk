# SPDX-License-Identifier: Apache-2.0
TARGET_BOARD_PLATFORM := sun
TARGET_PROVIDES_FACE_HAL := true
TARGET_PROVIDES_POWERHAL := true
IS_OFFICIAL := false

# Give the speaker 16 ms to wake before the GMS click. First copy wins.
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/proprietary/product/media/audio/ui/Effect_Tick.ogg:$(TARGET_COPY_OUT_PRODUCT)/media/audio/ui/Effect_Tick.ogg

$(call inherit-product, $(SRC_TARGET_DIR)/product/core_64_bit_only.mk)
$(call inherit-product, $(SRC_TARGET_DIR)/product/full_base_telephony.mk)
$(call inherit-product, $(SRC_TARGET_DIR)/product/virtual_ab_ota/android_t_baseline.mk)
$(call inherit-product, packages/modules/Virtualization/build/apex/product_packages.mk)
$(call inherit-product, vendor/neoteric/target/product/neoteric-target.mk)
$(call soong_config_set_bool,pentas,moment,true)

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

PRODUCT_BUILD_VENDOR_IMAGE := false
PRODUCT_BUILD_ODM_IMAGE := false
PRODUCT_BUILD_VENDOR_DLKM_IMAGE := false
PRODUCT_BUILD_SYSTEM_DLKM_IMAGE := false
PRODUCT_BUILD_RAMDISK_IMAGE := false
PRODUCT_BUILD_VBMETA_IMAGE := false

PRODUCT_SOONG_NAMESPACES += $(LOCAL_PATH)

PRODUCT_PACKAGE_OVERLAYS += $(LOCAL_PATH)/overlay/Dolby
PRODUCT_ENFORCE_RRO_EXCLUDED_OVERLAYS += $(LOCAL_PATH)/overlay/Dolby

$(call inherit-product, hardware/pin-layout/pin-layout.mk)
DEVICE_PACKAGE_OVERLAYS += $(LOCAL_PATH)/overlay/PinLayout
PRODUCT_ENFORCE_RRO_EXCLUDED_OVERLAYS += $(LOCAL_PATH)/overlay/PinLayout

PRODUCT_SOURCE_ROOT_DIRS += \
    -vendor/nxp/opensource/halimpl \
    -vendor/nxp/opensource/libnfc_halimpl_extn

PRODUCT_PACKAGES += \
    CarrierConfigOverlay \
    FrameworkOverlay \
    SettingsOverlay \
    SystemUIOverlay \
    TelephonyOverlay \
    WifiOverlay

PRODUCT_PACKAGES += \
    ThermalProfilesApp \
    XiaomiCharging \
    LunarisDolby \
    PowerKeeperCompat

QCOM_COMMON_PATH := device/qcom/common
include $(QCOM_COMMON_PATH)/system/perf/qti-perf.mk
# The workload classifier needs libtflite from vendor/perf/qti-perf.mk.
PRODUCT_PACKAGES += libtflite

$(call inherit-product, hardware/touchfeature/touchfeature.mk)

PRODUCT_PACKAGES += dual-ambient-light brightness-memory wake-gestures thermal-profiles-service
PRODUCT_SYSTEM_SERVER_JARS_EXTRA += \
    system_ext:dual-ambient-light \
    system_ext:brightness-memory \
    system_ext:wake-gestures \
    system_ext:thermal-profiles-service

PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/configs/touch-controls.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/touch-controls.xml \
    $(LOCAL_PATH)/configs/thermal-profiles.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/thermal-profiles.xml \
    $(LOCAL_PATH)/display/dual_ambient_light.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/displayconfig/dual_ambient_light.xml \
    $(LOCAL_PATH)/display/brightness_memory.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/displayconfig/brightness_memory.xml \
    $(LOCAL_PATH)/display/panel.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/displayconfig/display_id_4630946682710401939.xml \
    $(LOCAL_PATH)/display/panel.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/displayconfig/display_id_4630947212918452371.xml

PRODUCT_PRODUCT_PROPERTIES += media.settings.xml=/vendor/etc/media_profiles_sun.xml

# Bit 7 skips CHECKER_MIALGO_SD, which traps while formatting its EV list.
PRODUCT_PRODUCT_PROPERTIES += persist.vendor.camera.aiasd.CloseChecker=128

# MiFace's secure camera uses TVMMink in the stock Trusted VM (OS4.0.5.0.XOCCNXM).
PRODUCT_PACKAGES += \
    product_vm-system_mountpoint \
    vendor.qti.qvirt-service_rs \
    qcrosvm

PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/proprietary/product/firmware/vm-system/system.img:$(TARGET_COPY_OUT_PRODUCT)/firmware/vm-system/system.img \
    $(LOCAL_PATH)/proprietary/system_ext/etc/seccomp_policy/qcrosvm.policy:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/seccomp_policy/qcrosvm.policy

PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/network/disable-minetd.rc:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/init/disable-minetd.rc

PRODUCT_SOONG_NAMESPACES += $(QCOM_COMMON_PATH)/system/overlay
PRODUCT_PACKAGES += NcmTetheringResCommon_Sys

PRODUCT_PRODUCT_PROPERTIES += \
    bluetooth.profile.a2dp.source.enabled=true \
    bluetooth.profile.avrcp.target.enabled=true \
    bluetooth.profile.bas.client.enabled=true \
    bluetooth.profile.hfp.ag.enabled=true \
    bluetooth.profile.hid.device.enabled=true \
    bluetooth.profile.hid.host.enabled=true \
    bluetooth.profile.map.server.enabled=true \
    bluetooth.profile.opp.enabled=true \
    bluetooth.profile.pan.nap.enabled=true \
    bluetooth.profile.pan.panu.enabled=true \
    bluetooth.profile.pbap.server.enabled=true \
    ro.bluetooth.leaudio_offload.supported=true

PRODUCT_PACKAGES += libaudiohalvendorextn
PRODUCT_SYSTEM_EXT_PROPERTIES += ro.audio.ihaladaptervendorextension_enabled=true

# Override the stock 150-step media scale with AudioService's phone defaults.
PRODUCT_PRODUCT_PROPERTIES += \
    ro.config.media_vol_steps=15 \
    ro.config.media_vol_default=5

# AOSP AIDL converters cannot parse the ODM audio policy extensions.
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/audio/policy.rc:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/init/audio-policy.rc \
    $(LOCAL_PATH)/audio/audio_module_config_primary.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/audio-policy/audio_module_config_primary.xml \
    $(LOCAL_PATH)/audio/audio_policy_engine_product_strategies_mi.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/audio-policy/audio_policy_engine_product_strategies_mi.xml \
    $(LOCAL_PATH)/audio/audio_policy_engine_stream_volumes_mi.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/audio-policy/audio_policy_engine_stream_volumes_mi.xml

# Keep DSDS discoverable when only one modem is active.
PRODUCT_SYSTEM_EXT_PROPERTIES += telephony.active_modems.max_count=2

PRODUCT_SOONG_NAMESPACES += vendor/qcom/common/system/telephony
PRODUCT_PACKAGES += ims QtiTelephony qcrilhook qcrilmsgtunnel
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/ims/permissions.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/permissions/privapp-permissions-ims.xml \
    vendor/qcom/common/system/telephony/proprietary/system_ext/etc/permissions/qcrilhook.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/permissions/qcrilhook.xml \
    vendor/qcom/common/system/telephony/proprietary/system_ext/lib64/libSurfaceUtil_jni.so:$(TARGET_COPY_OUT_SYSTEM_EXT)/lib64/libSurfaceUtil_jni.so

PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/permissions/privapp-permissions-velvet.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/permissions/privapp-permissions-velvet.xml

# Drop Device Health Services so it cannot push modelId:12 over BrightnessMemory.
PRODUCT_PACKAGES += disable-turbo-preload.xml

PRODUCT_PACKAGES += OpenEUICC
PRODUCT_COPY_FILES += \
    frameworks/native/data/etc/android.hardware.telephony.euicc.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/permissions/android.hardware.telephony.euicc.xml
