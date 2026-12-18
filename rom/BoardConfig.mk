#
# SPDX-License-Identifier: Apache-2.0
#
# Include after the device sets TARGET_FS_CONFIG_GEN and its sepolicy directories.

ASTEROIDSPARTS_PATH := packages/apps/AsteroidsParts
ASTEROIDSPARTS_GLYPH ?= false

ifeq ($(ASTEROIDSPARTS_GLYPH),true)
ifeq ($(wildcard $(ASTEROIDSPARTS_PATH)/rom/glyph/asteroids-glyph.x509.pem),)
$(error Missing rom/glyph/asteroids-glyph.x509.pem. Run rom/sign-apks.sh first)
endif

TARGET_FS_CONFIG_GEN += $(ASTEROIDSPARTS_PATH)/rom/config.fs
BOARD_VENDOR_SEPOLICY_DIRS += $(ASTEROIDSPARTS_PATH)/rom/sepolicy/vendor
SYSTEM_EXT_PUBLIC_SEPOLICY_DIRS += $(ASTEROIDSPARTS_PATH)/rom/sepolicy/public
SYSTEM_EXT_PRIVATE_SEPOLICY_DIRS += $(ASTEROIDSPARTS_PATH)/rom/sepolicy/private
endif
