#
# SPDX-License-Identifier: Apache-2.0
#
# Inherit before the device adds its own DEVICE_PACKAGE_OVERLAYS, so these values win.

ASTEROIDSPARTS_PATH := packages/apps/AsteroidsParts

# Native Glyph ownership. Needs the AW20036 lease driver and the device cleanup.
ASTEROIDSPARTS_GLYPH ?= false

PRODUCT_PACKAGES += \
    AsteroidsParts \
    GlyphEngine \
    asteroids-assist-key

DEVICE_PACKAGE_OVERLAYS += $(ASTEROIDSPARTS_PATH)/rom/overlay

ifeq ($(ASTEROIDSPARTS_GLYPH),true)
PRODUCT_PACKAGES += asteroids-glyph-host.xml
endif
