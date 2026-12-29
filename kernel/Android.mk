# SPDX-License-Identifier: Apache-2.0
LOCAL_PATH := $(call my-dir)

ifeq ($(TARGET_DEVICE),dada)
vendor_files := $(TARGET_DEVICE_DIR)/proprietary
kernel_intermediates := $(call intermediates-dir-for,PACKAGING,sun_kernel)
kleaf_bin := $(KERNEL_WORKSPACE)/bazel-bin
built_gki := $(kleaf_bin)/common/kernel_aarch64
gki_dir := $(or $(PREBUILT_GKI_DIR),$(built_gki))
module_blocklist := $(KERNEL_WORKSPACE)/sm8750/modules.vendor_blocklist.msm.sun

KERNEL_BUILD_CMD ?= bash build/bazel_msm_rules/build.sh
.PHONY: kernel dada-kernel
dada-kernel: kernel
kernel:
	$(hide) cd $(KERNEL_WORKSPACE) && $(KERNEL_BUILD_CMD)
	$(hide) mkdir -p $(PRODUCT_OUT)
	$(hide) cp -f $(built_gki)/Image $(PRODUCT_OUT)/kernel

external_modules := $(addprefix $(kleaf_bin)/,$(file <$(LOCAL_PATH)/modules.external))
system_dlkm_modules := $(addprefix $(gki_dir)/,$(notdir $(file <$(LOCAL_PATH)/modules.load.system_dlkm)))

kleaf-module-path = $(or $(filter %/$(1),$(external_modules) $(system_dlkm_modules)),$(kleaf_bin)/sun/$(1))
ramdisk_modules := $(foreach m,$(file <$(LOCAL_PATH)/modules.load.recovery),$(call kleaf-module-path,$(m)))
vendor_dlkm_modules := $(foreach m,$(file <$(LOCAL_PATH)/modules.load.vendor_dlkm),$(call kleaf-module-path,$(m)))

kernel_release := $(built_gki)/include/config/kernel.release
kernel_metadata := $(kernel_release) $(built_gki)/modules.builtin $(built_gki)/modules.builtin.modinfo
module_stager := $(LOCAL_PATH)/stage.py
module_stage_deps := $(module_stager) $(LOCAL_PATH)/modules.external $(DEPMOD)
avb_footer_args := --algorithm NONE --hash_algorithm sha256

ifdef PREBUILT_GKI_DIR
boot_kernel := $(kernel_intermediates)/Image
gki_metadata := $(gki_dir)/gki-info.txt
$(boot_kernel): $(gki_dir)/Image.lz4 $(LZ4)
	$(hide) mkdir -p $(dir $@)
	$(hide) $(LZ4) -qdf $< $@
else
boot_kernel := $(built_gki)/Image
gki_metadata := $(kernel_metadata)
endif

bootimage: $(PRODUCT_OUT)/boot.img
$(PRODUCT_OUT)/boot.img: $(boot_kernel) $(MKBOOTIMG) $(AVBTOOL)
	$(hide) mkdir -p $(dir $@)
	$(hide) $(MKBOOTIMG) --header_version 4 --kernel $(boot_kernel) --output $@
	$(hide) $(AVBTOOL) add_hash_footer $(avb_footer_args) --image $@ --partition_name boot \
	    --partition_size 100663296 --rollback_index 1793491200 \
	    --prop com.android.build.boot.os_version:15 \
	    --prop com.android.build.boot.security_patch:2026-11-01

boot_files := $(vendor_files)/boot
ramdisk_archive := $(kernel_intermediates)/vendor_ramdisk.cpio.lz4
$(ramdisk_archive): $(module_stage_deps) $(ramdisk_modules) $(module_blocklist) $(boot_files)/fstab.qcom \
        $(LOCAL_PATH)/modules.load.platform $(LOCAL_PATH)/modules.load.recovery $(MKBOOTFS) $(LZ4)
	$(hide) python3 $(module_stager) ramdisk $@ $(DEPMOD) --fstab $(boot_files)/fstab.qcom \
	    --blocklist $(module_blocklist) --mkbootfs $(MKBOOTFS) --lz4 $(LZ4) --modules $(ramdisk_modules)

vendorbootimage: $(PRODUCT_OUT)/vendor_boot.img
$(PRODUCT_OUT)/vendor_boot.img: $(ramdisk_archive) $(boot_files)/dtb $(boot_files)/cmdline \
        $(boot_files)/bootconfig $(MKBOOTIMG) $(AVBTOOL)
	$(hide) $(MKBOOTIMG) --header_version 4 --pagesize 4096 --base 0 \
	    --kernel_offset 0x8000 --ramdisk_offset 0x1000000 --tags_offset 0x100 \
	    --dtb_offset 0x1f00000 --dtb $(boot_files)/dtb --vendor_cmdline "$$(cat $(boot_files)/cmdline)" \
	    --vendor_bootconfig $(boot_files)/bootconfig --vendor_ramdisk $(ramdisk_archive) --vendor_boot $@
	$(hide) $(AVBTOOL) add_hash_footer $(avb_footer_args) --image $@ --partition_name vendor_boot \
	    --partition_size 100663296

dlkm_deps := $(module_stage_deps) $(LOCAL_PATH)/file_contexts $(MKEROFS) $(AVBTOOL) $(HOST_OUT_EXECUTABLES)/fec
system_dlkmimage: $(PRODUCT_OUT)/system_dlkm.img
$(PRODUCT_OUT)/system_dlkm.img: $(dlkm_deps) $(system_dlkm_modules) $(gki_metadata) \
        $(LOCAL_PATH)/modules.load.system_dlkm $(wildcard $(vendor_files)/system_dlkm/etc/*)
	$(hide) python3 $(module_stager) system_dlkm $@ $(DEPMOD) --release $(firstword $(gki_metadata)) \
	    --etc $(vendor_files)/system_dlkm/etc --mkfs $(MKEROFS) --modules $(system_dlkm_modules)
	$(hide) PATH=$(HOST_OUT_EXECUTABLES):$$PATH $(AVBTOOL) add_hashtree_footer $(avb_footer_args) \
	    --image $@ --partition_name system_dlkm \
	    --partition_size 15282176 --prop com.android.build.system_dlkm.os_version:15

vendor_dlkmimage: $(PRODUCT_OUT)/vendor_dlkm.img
$(PRODUCT_OUT)/vendor_dlkm.img: $(dlkm_deps) $(vendor_dlkm_modules) $(module_blocklist) $(kernel_metadata) \
        $(LOCAL_PATH)/modules.load.vendor_dlkm $(wildcard $(vendor_files)/vendor_dlkm/etc/*)
	$(hide) python3 $(module_stager) vendor_dlkm $@ $(DEPMOD) --release $(kernel_release) \
	    --etc $(vendor_files)/vendor_dlkm/etc --mkfs $(MKEROFS) --blocklist $(module_blocklist) --modules $(vendor_dlkm_modules)
	$(hide) PATH=$(HOST_OUT_EXECUTABLES):$$PATH $(AVBTOOL) add_hashtree_footer $(avb_footer_args) \
	    --image $@ --partition_name vendor_dlkm \
	    --partition_size 88543232 --prop com.android.build.vendor_dlkm.os_version:15

.PHONY: dada-kernel-images dada-boot-images dada-dlkm-images
dada-kernel-images: dada-boot-images dada-dlkm-images
dada-boot-images: bootimage vendorbootimage
dada-dlkm-images: system_dlkmimage $(if $(PREBUILT_GKI_DIR),,vendor_dlkmimage)
ifdef KERNEL_DIST_DIR
image_dist := $(KERNEL_DIST_DIR)$(if $(PREBUILT_GKI_DIR),/official)
dada-boot-images: PRIVATE_IMAGES := boot.img vendor_boot.img
dada-dlkm-images: PRIVATE_IMAGES := system_dlkm.img $(if $(PREBUILT_GKI_DIR),,vendor_dlkm.img)
dada-boot-images dada-dlkm-images:
	$(hide) mkdir -p $(image_dist)
	$(hide) cp -f $(addprefix $(PRODUCT_OUT)/,$(PRIVATE_IMAGES)) $(image_dist)/
endif
endif
