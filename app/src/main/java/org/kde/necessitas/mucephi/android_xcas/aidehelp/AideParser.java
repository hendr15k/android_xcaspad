package org.kde.necessitas.mucephi.android_xcas.aidehelp;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Created by leonel on 24/11/17.
 */

public final class AideParser {

    private static volatile List<JSONObject> mDataset = null;
    private static volatile String mDatasetLang = null;
    private static AideParser instance = null;

    public static synchronized List<JSONObject> getDataset(Context context, String index_lang_help){

        if(instance == null){
            instance = new AideParser();
        }

        return instance.getJSONhelpDataset(context, index_lang_help);
    }

    public static synchronized void reset(){
        mDataset = null;
        mDatasetLang = null;
    }

    public static synchronized List<JSONObject> getJSONhelpDataset(Context context, String index_lang_help){

        if (index_lang_help == null) {
            index_lang_help = FALLBACK_LANG;
        }
        if(mDataset != null && index_lang_help.equals(mDatasetLang)){
            return new ArrayList<>(mDataset);
        }

        List<JSONObject> parsed = new ArrayList<JSONObject>();
        try {

            InputStream instream = context.getAssets().open("help_xcas.json");

            if (instream != null) {
                List<JSONObject> result = parseLines(new BufferedReader(new InputStreamReader(instream, "UTF-8")), index_lang_help);
                instream.close();
                if (!result.isEmpty()) {
                    // Sort once so HelpDetailActivity's binarySearch works
                    // regardless of the file order in help_xcas.json.
                    Collections.sort(result, new Comparator<JSONObject>() {
                        @Override
                        public int compare(JSONObject a, JSONObject b) {
                            String fa = a.optString("function", "");
                            String fb = b.optString("function", "");
                            return fa.compareToIgnoreCase(fb);
                        }
                    });
                    parsed = result;
                }
            }
        } catch (Exception ex) {
            ex.printStackTrace();
        }

        // Only cache a complete parse; a partial/empty result must not
        // poison the cache for the rest of the process.
        if (!parsed.isEmpty()) {
            mDataset = parsed;
            mDatasetLang = index_lang_help;
            return new ArrayList<>(parsed);
        }
        return parsed;
    }

    /** Fallback language used when the requested help language has no text.
     *  Covers the untranslated slots in help_xcas.json (5, 6, 7) and any
     *  future language id without full coverage. */
    static final String FALLBACK_LANG = "2";

    /** Parses one JSON help object per line; extracted for unit testing without Android assets.
     *  Bad lines are skipped instead of aborting the whole file. */
    static List<JSONObject> parseLines(BufferedReader buffreader, String indexLangHelp) throws Exception {
        List<JSONObject> out = new ArrayList<>();
        try {
            String line;

            while ((line = buffreader.readLine()) != null){
                if (line.trim().isEmpty()) {
                    continue;
                }
                try {
                    JSONObject function = new JSONObject(line);
                    JSONObject langs = function.getJSONObject("langs");
                    String describe = describeFor(langs, indexLangHelp);
                    function.put("describe", describe);
                    function.put("related", JArrayToList(function.optJSONArray("related")));
                    function.put("examples", JArrayToList(function.optJSONArray("examples")));
                    if (!function.has("args") || function.isNull("args")) {
                        function.put("args", "");
                    }
                    out.add(function);
                } catch (Exception perLine) {
                    // Skip schema-drifted / truncated lines; one bad entry
                    // must not blank the entire help dataset.
                    perLine.printStackTrace();
                }
            }
        } finally {
            buffreader.close();
        }
        return out;
    }

    /** Returns the help text for the requested language, falling back to
     *  English when the entry is missing or blank (whitespace-only).
     *  Unknown language ids without any usable fallback still throw
     *  JSONException, preserving the previous strict behaviour. */
    static String describeFor(JSONObject langs, String indexLangHelp) throws JSONException {
        String describe = langs.optString(indexLangHelp, null);
        if (describe != null && !describe.trim().isEmpty()) {
            return describe;
        }
        String fallback = langs.optString(FALLBACK_LANG, null);
        if (fallback != null && !fallback.trim().isEmpty()) {
            return fallback;
        }
        return langs.getString(indexLangHelp);
    }

    private static List<String> JArrayToList(JSONArray array){

        List<String> list = new ArrayList<String>();
        if (array == null) {
            return list;
        }

        int len = array.length();

        for (int i=0; i<len; i++){
            try {
                list.add(array.getString(i));
            } catch (JSONException e) {
                e.printStackTrace();
            }
        }

        return list;
    }
}
