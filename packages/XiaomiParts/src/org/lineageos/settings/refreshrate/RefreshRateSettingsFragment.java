/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.refreshrate;

import org.lineageos.settings.R;
import org.lineageos.settings.utils.AppListFragment;

public class RefreshRateSettingsFragment extends AppListFragment {
    @Override
    protected void configure() {
        getPreferenceManager().setSharedPreferencesName(RefreshRateUtils.PREFS_NAME);
        final int[] refreshRates = RefreshRateUtils.getSupportedRefreshRates(requireContext());
        mEntries = new CharSequence[refreshRates.length + 1];
        mEntryValues = new CharSequence[refreshRates.length + 1];
        mEntries[0] = getString(R.string.refresh_rate_default);
        mEntryValues[0] = RefreshRateUtils.REFRESH_RATE_DEFAULT;
        for (int i = 0; i < refreshRates.length; i++) {
            mEntries[i + 1] = getString(R.string.refresh_rate_hz, refreshRates[i]);
            mEntryValues[i + 1] = String.valueOf(refreshRates[i]);
        }
    }
}
