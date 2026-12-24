# SPDX-License-Identifier: Apache-2.0
HARDWARE_PATH := $(call my-dir)
PRODUCT_SOONG_NAMESPACES += $(HARDWARE_PATH)

# The stock vendor supplies the NFC HAL and its vendor extension.
PRODUCT_SOURCE_ROOT_DIRS += \
    -vendor/nxp/opensource/halimpl \
    -vendor/nxp/opensource/libnfc_halimpl_extn

PRODUCT_PACKAGES += \
    FrameworkResDada \
    SettingsResDada \
    SystemUIResDada \
    WifiResDada

PRODUCT_PACKAGES += \
    AppScheduling \
    XiaomiCharging \
    XiaomiDolby \
    PowerKeeperCompat \
    XiaomiParts

# Use the system clients only; the retained vendor runs the perf HAL.
QCOM_COMMON_PATH := device/qcom/common
include $(QCOM_COMMON_PATH)/system/perf/qti-perf.mk
# The system-side workload classifier needs the platform library from the omitted vendor makefile.
PRODUCT_PACKAGES += libtflite

PRODUCT_PACKAGES += dual-ambient-light brightness-memory wake-gestures app-scheduling-service
PRODUCT_SYSTEM_SERVER_JARS_EXTRA += \
    system_ext:dual-ambient-light \
    system_ext:brightness-memory \
    system_ext:wake-gestures \
    system_ext:app-scheduling-service

PRODUCT_COPY_FILES += \
    $(HARDWARE_PATH)/configs/scheduling.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/app-scheduling.xml \
    $(HARDWARE_PATH)/display/dual_ambient_light.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/displayconfig/dual_ambient_light.xml \
    $(HARDWARE_PATH)/display/brightness_memory.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/displayconfig/brightness_memory.xml \
    $(HARDWARE_PATH)/display/panel.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/displayconfig/display_id_4630946682710401939.xml \
    $(HARDWARE_PATH)/display/panel.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/displayconfig/display_id_4630947212918452371.xml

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
    $(HARDWARE_PATH)/audio/policy.rc:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/init/audio-policy.rc \
    $(HARDWARE_PATH)/audio/audio_module_config_primary.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/audio-policy/audio_module_config_primary.xml \
    $(HARDWARE_PATH)/audio/audio_policy_engine_product_strategies_mi.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/audio-policy/audio_policy_engine_product_strategies_mi.xml \
    $(HARDWARE_PATH)/audio/audio_policy_engine_stream_volumes_mi.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/audio-policy/audio_policy_engine_stream_volumes_mi.xml

# The stock vendor exposes IImsRadio and IQcRilAudio for each slot.
# QtiTelephony forwards the modem's voice session parameters to AudioManager.
PRODUCT_SOONG_NAMESPACES += vendor/qcom/common/system/telephony
PRODUCT_PACKAGES += ims TelephonyResDada CarrierConfigResDada
PRODUCT_PACKAGES += QtiTelephony qcrilhook qcrilmsgtunnel
PRODUCT_COPY_FILES += \
    $(HARDWARE_PATH)/ims/permissions.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/permissions/privapp-permissions-ims.xml \
    vendor/qcom/common/system/telephony/proprietary/system_ext/etc/permissions/qcrilhook.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/permissions/qcrilhook.xml \
    vendor/qcom/common/system/telephony/proprietary/system_ext/lib64/libSurfaceUtil_jni.so:$(TARGET_COPY_OUT_SYSTEM_EXT)/lib64/libSurfaceUtil_jni.so
