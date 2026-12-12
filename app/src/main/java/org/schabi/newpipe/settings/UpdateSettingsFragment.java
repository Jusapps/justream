package org.schabi.newpipe.settings;

import android.os.Bundle;

import androidx.preference.Preference;

import org.schabi.newpipe.NewVersionWorker;
import org.schabi.newpipe.R;

public class UpdateSettingsFragment extends BasePreferenceFragment {
    private final Preference.OnPreferenceChangeListener updatePreferenceChange
            = (preference, checkForUpdates) -> {
        defaultPreferences.edit()
                .putBoolean(getString(R.string.update_app_key), (boolean) checkForUpdates).apply();

        if ((boolean) checkForUpdates) {
            NewVersionWorker.enqueueNewVersionCheckingWork(requireContext(), true);
            NewVersionWorker.scheduleDailyCheck(requireContext()); // fork
        } else {
            NewVersionWorker.cancelDailyCheck(requireContext()); // fork
        }
        return true;
    };

    private final Preference.OnPreferenceClickListener manualUpdateClick
            = preference -> {
        // fork: checks the app's own update file and shows what it found
        org.schabi.newpipe.updates.UpdateFeed.checkNow(this);
        return true;
    };

    @Override
    public void onCreatePreferences(final Bundle savedInstanceState, final String rootKey) {
        addPreferencesFromResourceRegistry();

        findPreference(getString(R.string.update_app_key))
                .setOnPreferenceChangeListener(updatePreferenceChange);
        findPreference(getString(R.string.manual_update_key))
                .setOnPreferenceClickListener(manualUpdateClick);
        // fork: which build is installed; there are no pre-releases to opt into
        findPreference(getString(R.string.manual_update_key)).setSummary(
                "Installed: " + org.schabi.newpipe.updates.UpdateFeed.INSTANCE.getInstalledLabel());
        findPreference(getString(R.string.show_prerelease_key)).setVisible(false);
    }
}
