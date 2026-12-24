// SPDX-License-Identifier: Apache-2.0
package me.sandai.scheduling;

import me.sandai.power.ProfilePolicy;
import me.sandai.power.ThermalRequest;

final class AppPolicy {
    static final int GAME = 19;
    static final int PERFORMANCE_GAME = 18;

    static ThermalRequest resolve(ProfilePolicy policy, ThermalRequest matched) {
        // An unmatched automatic row releases ownership. Fixed Normal is a real request for 0.
        return policy.resolve(null, () -> matched != null && matched.scenario == 0
                && matched.profile == 0 ? null : matched);
    }

    static boolean gameTouch(int override, boolean game) {
        return override == ProfilePolicy.AUTO ? game
                : override == GAME || override == PERFORMANCE_GAME;
    }
}
