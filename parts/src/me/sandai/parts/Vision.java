// SPDX-License-Identifier: Apache-2.0
package me.sandai.parts;

import android.content.SharedPreferences;
import android.hardware.display.DisplayManager;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;
import android.view.Display;

import java.util.Arrays;
import java.util.stream.IntStream;

/** Control Android's advertised HDR formats, never override panel or codec capabilities. */
final class Vision {
    private static final int DV = Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION;
    private final DisplayManager displays;

    Vision(DisplayManager displays) { this.displays = displays; }

    boolean supported() {
        Display panel = displays.getDisplay(Display.DEFAULT_DISPLAY);
        if (panel == null || Arrays.stream(panel.getReportedHdrTypes()).noneMatch(t -> t == DV)) {
            return false;
        }
        for (MediaCodecInfo info : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
            if (info.isEncoder()) continue;
            for (String mime : info.getSupportedTypes()) {
                if (MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION.equalsIgnoreCase(mime)) return true;
            }
        }
        return false;
    }

    boolean allowed() {
        return displays.areUserDisabledHdrTypesAllowed()
                || Arrays.stream(displays.getUserDisabledHdrTypes()).noneMatch(t -> t == DV);
    }

    boolean canChange() {
        // Applying a dormant manual list would also disable unrelated HDR formats.
        return !displays.areUserDisabledHdrTypesAllowed()
                || Arrays.stream(displays.getUserDisabledHdrTypes()).allMatch(t -> t == DV);
    }

    void setAllowed(boolean allow, SharedPreferences prefs) {
        if (!canChange()) throw new IllegalStateException("Other HDR preferences are inactive");
        if (allowed() == allow) return;
        int[] before = displays.getUserDisabledHdrTypes();
        boolean auto = displays.areUserDisabledHdrTypesAllowed();
        int[] after = allow ? Arrays.stream(before).filter(t -> t != DV).toArray()
                : IntStream.concat(Arrays.stream(before), IntStream.of(DV)).distinct().toArray();
        displays.setUserDisabledHdrTypes(after);
        if (auto) {
            displays.setAreUserDisabledHdrTypesAllowed(false);
            prefs.edit().putBoolean("restore_auto_hdr", true).apply();
        } else if (allow && prefs.getBoolean("restore_auto_hdr", false)) {
            if (after.length == 0) displays.setAreUserDisabledHdrTypesAllowed(true);
            prefs.edit().remove("restore_auto_hdr").apply();
        }
        if (allowed() != allow) throw new IllegalStateException("HDR preference rejected");
    }
}
