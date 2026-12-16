// SPDX-License-Identifier: Apache-2.0
package me.sandai.dolby;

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
        if (panel == null || panel.getHdrCapabilities() == null
                || Arrays.stream(panel.getReportedHdrTypes()).noneMatch(t -> t == DV)) {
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
        int[] before = displays.getUserDisabledHdrTypes();
        boolean auto = displays.areUserDisabledHdrTypesAllowed();
        if (auto && Arrays.stream(before).anyMatch(t -> t != DV)) {
            throw new IllegalStateException("Other HDR preferences are inactive");
        }
        boolean listed = Arrays.stream(before).anyMatch(t -> t == DV);
        if ((auto || !listed) == allow) return;
        if (auto) {
            if (!listed) displays.setUserDisabledHdrTypes(new int[]{DV});
            displays.setAreUserDisabledHdrTypesAllowed(false);
            prefs.edit().putBoolean("restore_auto_hdr", true)
                    .putBoolean("was_listed", listed).apply();
        } else if (allow && before.length == 1 && prefs.getBoolean("restore_auto_hdr", false)) {
            displays.setAreUserDisabledHdrTypesAllowed(true);
            if (!prefs.getBoolean("was_listed", false)) {
                displays.setUserDisabledHdrTypes(new int[0]);
            }
            prefs.edit().clear().apply();
        } else {
            int[] after = allow ? Arrays.stream(before).filter(t -> t != DV).toArray()
                    : IntStream.concat(Arrays.stream(before), IntStream.of(DV)).toArray();
            displays.setUserDisabledHdrTypes(after);
            prefs.edit().clear().apply();
        }
        if (allowed() != allow) throw new IllegalStateException("HDR preference rejected");
    }
}
