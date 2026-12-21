/*
 *  Copyright (C) 2011 Leonel Hernández Sandoval.
 *
 *  This program is free software; you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation; either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  This program is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU General Public License for more details.
 *
 *  You should have received a copy of the GNU General Public License
 *  along with this program; if not, write to the Free Software
 *  Foundation, Inc., 59 Temple Place, Suite 330, Boston, MA  02111-1307  USA
 */

package org.kde.necessitas.mucephi.android_xcas;

import android.content.Intent;
import android.content.SharedPreferences;
import androidx.appcompat.app.AppCompatActivity;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.LinkedList;

public class SettingsActivity extends AppCompatActivity {

    private class Lang {

        int id;
        String lang;

        public Lang(int id, String lang) {
            this.id = id;
            this.lang = lang;
        }

        @Override
        public String toString(){
            return lang;
        }

        public int getId(){
            return id;
        }
    }

    final Intent RETURNSETTINGS = new Intent();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        fixEdgeToEdgeActionBarOverlap();

        Spinner splangs = findViewById(R.id.spinner_langs);

        final SharedPreferences settings = getSharedPreferences(AppSpace.PREFS_XCASPAD, 0);

        LinkedList<Lang> langs = new LinkedList<Lang>();

        langs.add(new Lang(1, "Français"));
        langs.add(new Lang(2, "English"));
        langs.add(new Lang(3, "Español"));
        langs.add(new Lang(4, "Ελληνικά"));
        langs.add(new Lang(5, "Deutsch"));
        langs.add(new Lang(8, "中文"));
        langs.add(new Lang(9, "Русский"));

        ArrayAdapter<Lang> spiner_adapter = new ArrayAdapter<Lang>(this, android.R.layout.simple_spinner_item, langs);
        spiner_adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);

        splangs.setAdapter(spiner_adapter);

        String index_lang_help = settings.getString("lang_help", "2");
        if (index_lang_help == null) {
            index_lang_help = "2";
        }

        int selectedLang = 2;
        try {
            selectedLang = Integer.parseInt(index_lang_help.trim());
        } catch (NumberFormatException e) {
            selectedLang = 2;
            index_lang_help = "2";
            settings.edit().putString("lang_help", "2").apply();
        }
        int selPos = -1;
        for(int pos = 0; pos < langs.size(); pos++) {
            if(langs.get(pos).id == selectedLang) {
                selPos = pos;
                break;
            }
        }
        if (selPos < 0) {
            // Legacy/unknown id (e.g. slots 6/7): fall back to English entry.
            for (int pos = 0; pos < langs.size(); pos++) {
                if (langs.get(pos).id == 2) {
                    selPos = pos;
                    break;
                }
            }
            settings.edit().putString("lang_help", "2").apply();
        }
        if (selPos >= 0) {
            splangs.setSelection(selPos);
        }

        splangs.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {

            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                if (parent.getId() == R.id.spinner_langs) {
                    String lid = "" + ((Lang) parent.getItemAtPosition(pos)).getId();
                    SharedPreferences.Editor editor = settings.edit();
                    editor.putString("lang_help", lid);
                    editor.commit();
                    // Reset immediately so a Back-press exit cannot leave a
                    // stale-language cache behind (see XcasPadActivity).
                    org.kde.necessitas.mucephi.android_xcas.aidehelp.AideParser.reset();
                    RETURNSETTINGS.putExtra("changed", "lang");
                    setResult(RESULT_OK, RETURNSETTINGS);
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> view) {

            }

        });

        final SeekBar historySeek = findViewById(R.id.seek_history_limit);
        historySeek.setMax(History.MAX_ENTRIES);
        final TextView historyValueLabel = findViewById(R.id.txt_history_limit_value);
        final History history = History.get(this);
        historySeek.setProgress(history.getMaxEntries());
        historyValueLabel.setText(getString(R.string.settings_history_limit, history.getMaxEntries()));
        historySeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            private boolean snapping;

            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int snapped = Math.max(History.MIN_ENTRIES, Math.min(History.MAX_ENTRIES, progress));
                historyValueLabel.setText(getString(R.string.settings_history_limit, snapped));
                if (fromUser && snapped != progress && !snapping) {
                    snapping = true;
                    seekBar.setProgress(snapped);
                    snapping = false;
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                history.setMaxEntries(Math.max(History.MIN_ENTRIES, seekBar.getProgress()));
            }
        });

        final com.google.android.material.switchmaterial.SwitchMaterial hapticsSwitch = findViewById(R.id.switch_haptics);
        hapticsSwitch.setChecked(settings.getBoolean("haptics_enabled", true));
        hapticsSwitch.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton buttonView, boolean isChecked) {
                settings.edit().putBoolean("haptics_enabled", isChecked).apply();
                Haptics.setEnabled(buttonView.getContext(), isChecked);
            }
        });

        findViewById(R.id.btn_settings).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                RETURNSETTINGS.putExtra("changed", "lang");
                setResult(RESULT_OK, RETURNSETTINGS);
                finish();
            }
        });
    }

    /** API 35+ enforces edge-to-edge: AppCompat 1.6's ActionBarOverlayLayout
     *  offsets content by the action-bar height from the window top, but the
     *  window is already inset by the status bar, so content slides under the
     *  action bar. Pad the root by the status-bar height to push it down. */
    private void fixEdgeToEdgeActionBarOverlap() {
        if (android.os.Build.VERSION.SDK_INT < 35) {
            return;
        }
        int statusBar = 0;
        int resId = getResources().getIdentifier("status_bar_height", "dimen", "android");
        if (resId > 0) {
            statusBar = getResources().getDimensionPixelSize(resId);
        }
        int navBar = 0;
        int navId = getResources().getIdentifier("navigation_bar_height", "dimen", "android");
        if (navId > 0) {
            navBar = getResources().getDimensionPixelSize(navId);
        }
        if (statusBar <= 0 && navBar <= 0) {
            return;
        }
        android.view.ViewGroup content = findViewById(android.R.id.content);
        if (content != null && content.getChildCount() > 0) {
            android.view.View root = content.getChildAt(0);
            root.setPadding(root.getPaddingLeft(), root.getPaddingTop() + statusBar,
                    root.getPaddingRight(), root.getPaddingBottom() + navBar);
        }
    }
}
