/*  Copyright (C) 2011 Leonel Hernández Sandoval.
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

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.appcompat.app.AlertDialog;

import org.kde.necessitas.mucephi.android_xcas.adapteroperations.HolderOperation;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Created by leonel on 29/11/17.
 */
public class SessionFromSender {


    public interface OnLoadFromSender{
        /** Receives fully computed operations on the main thread. */
        void onLoadedResults(List<HolderOperation> results);
    }

    public static void load(final Context context, final OnLoadFromSender onLoadFromSender) {

        if (!(context instanceof Activity)) {
            return;
        }
        Intent intent = ((Activity) context).getIntent();
        String action = intent.getAction();
        String type = intent.getType();

        if (Intent.ACTION_VIEW.equals(action) && type != null) {
            if ("application/cas".equals(type)) {

                final AlertDialog progress = new AlertDialog.Builder(context)
                        .setMessage(context.getString(R.string.action_loading_session))
                        .setCancelable(false)
                        .create();
                if (context instanceof Activity && ((Activity) context).isFinishing()) {
                    return;
                }
                progress.show();

                ExecutorService executor = Executors.newSingleThreadExecutor();
                final Handler mainHandler = new Handler(Looper.getMainLooper());
                executor.execute(new Runnable() {
                    @Override
                    public void run() {
                        List<HolderOperation> computed = new ArrayList<>();
                        try {
                            // Read + parse off the UI thread; only the finished
                            // results are handed back on the main thread.
                            final List<String> listOperations = loadFromIntent(context);
                            for (String op : listOperations) {
                                computed.add(org.giac.xcaspad.Calculator.prettyPrint(op));
                            }
                        } catch (Throwable t) {
                            t.printStackTrace();
                        } finally {
                            final List<HolderOperation> results = computed;
                            mainHandler.post(new Runnable() {
                                @Override
                                public void run() {
                                    try {
                                        onLoadFromSender.onLoadedResults(results);
                                    } finally {
                                        try {
                                            progress.dismiss();
                                        } catch (Exception ignored) {
                                        }
                                    }
                                }
                            });
                            executor.shutdown();
                        }
                    }
                });
            }
        }
    }

    private static List<String> loadFromIntent(Context context) {

        BufferedReader br = null;
        List<String> list = new ArrayList<String>();

        Uri data = null;
        try {
            data = context instanceof Activity
                    ? ((Activity) context).getIntent().getData()
                    : null;
        } catch (Exception e) {
            e.printStackTrace();
            return list;
        }
        if (data == null) {
            return list;
        }

        try {
            InputStream is = context.getContentResolver().openInputStream(data);
            if (is == null) {
                return list;
            }
            br = new BufferedReader(new InputStreamReader(is, "UTF-8"));
            list = parseSessionLines(br);

        } catch (Exception e) {
            e.printStackTrace();
        } finally {
            try {
                if (br != null) br.close();
            } catch (Exception e) {
                e.printStackTrace();
            }
        }

        return list;
    }

    /**
     * Extracts the input expressions from a {@code .cas} reader.
     *
     * New format (written by SaveSession): input lines verbatim, followed by
     * output lines prefixed with {@code "ans> "}. Multi-line inputs are
     * re-joined until the output block starts, so a multi-line output can
     * never shift the pairing. Legacy files (strict input/output alternation,
     * no prefix) are still parsed the old way.
     *
     * Extracted for unit testing without an Android runtime.
     */
    static List<String> parseSessionLines(BufferedReader br) throws Exception {
        List<String> lines = new ArrayList<String>();
        String line;
        while ((line = br.readLine()) != null) {
            if (lines.size() >= MAX_SESSION_LINES) {
                break;
            }
            lines.add(line);
        }
        // Explicit format only when the FIRST line is tagged AND every
        // non-blank line is tagged; a legacy file whose content happens to
        // start with "in> " must stay on the legacy parser.
        boolean explicit = !lines.isEmpty() && lines.get(0).startsWith("in> ");
        if (explicit) {
            for (String l : lines) {
                if (!l.trim().isEmpty() && !l.startsWith("in> ") && !l.startsWith("ans>")) {
                    explicit = false;
                    break;
                }
            }
        }
        if (explicit) {
            return parseExplicitFormat(lines);
        }
        return parseLegacyFormat(lines);
    }

    /** Current format: every line tagged "in> " (input) or "ans> " (output).
     *  Lossless even when input lines start with "ans> " or outputs are empty. */
    private static List<String> parseExplicitFormat(List<String> lines) {
        List<String> out = new ArrayList<String>();
        StringBuilder current = null;
        for (String line : lines) {
            if (line.startsWith("in> ")) {
                if (current == null) {
                    current = new StringBuilder();
                } else {
                    current.append('\n');
                }
                current.append(unescapeLine(line.substring(4)));
            } else if (line.startsWith("ans>")) {
                if (current != null) {
                    out.add(current.toString());
                    current = null;
                }
            }
            // any other line is ignored
        }
        if (current != null) {
            out.add(current.toString());
        }
        return out;
    }

    /** Legacy format: strict input/output alternation, no prefixes. */
    private static final int MAX_SESSION_LINES = 50000;

    private static String unescapeLine(String line) {
        StringBuilder out = new StringBuilder(line.length());
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '\\' && i + 1 < line.length()) {
                char next = line.charAt(i + 1);
                if (next == 'r') {
                    out.append('\r');
                    i++;
                    continue;
                }
                if (next == '\\') {
                    out.append('\\');
                    i++;
                    continue;
                }
            }
            out.append(c);
        }
        return out.toString();
    }

    private static List<String> parseLegacyFormat(List<String> lines) {
        List<String> list = new ArrayList<String>();
        boolean keepInput = true;
        for (String line : lines) {
            if (keepInput && !line.trim().isEmpty()) {
                list.add(line);
            }
            keepInput = !keepInput;
        }
        return list;
    }
}
