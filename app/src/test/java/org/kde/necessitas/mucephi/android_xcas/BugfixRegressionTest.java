package org.kde.necessitas.mucephi.android_xcas;

import org.junit.Test;
import org.kde.necessitas.mucephi.android_xcas.adapteroperations.HolderOperation;
import org.kde.necessitas.mucephi.android_xcas.adapteroperations.OperationList;

import java.io.BufferedReader;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Regression tests for the bugfix batch (v1.22.0). Each test pins one
 * root-cause fix in a pure-Java seam so it fails on the pre-fix code.
 */
public class BugfixRegressionTest {

    // ---- OperationList bounds (was: swap/getItem threw IndexOutOfBounds) ----

    @Test
    public void testSwapOutOfBoundsIsNoOp() {
        HolderOperation a = new HolderOperation();
        HolderOperation b = new HolderOperation();
        OperationList list = new OperationList(new ArrayList<>(Arrays.asList(a, b)));
        final int[] changes = {0};
        list.setChangeListener(() -> changes[0]++);

        list.swap(0, 99);
        list.swap(-1, 0);
        list.swap(0, 0);

        assertEquals(2, list.getItemCount());
        assertEquals("invalid swaps must not notify", 0, changes[0]);
        assertTrue(list.getItem(0) == a);
        assertTrue(list.getItem(1) == b);
    }

    @Test
    public void testGetItemOutOfBoundsReturnsNull() {
        OperationList list = new OperationList(new ArrayList<HolderOperation>());
        assertNull(list.getItem(0));
        assertNull(list.getItem(-1));
    }

    // ---- UpdateChecker.compareVersions prerelease suffix ----

    @Test
    public void testCompareVersionsPrereleaseSuffix() {
        assertTrue(UpdateChecker.compareVersions("1.21.0b2", "1.21.0") < 0);
        assertTrue(UpdateChecker.compareVersions("1.21.0", "1.21.0b2") > 0);
        assertEquals(0, UpdateChecker.compareVersions("1.21.0b2", "1.21.0b2"));
        assertTrue(UpdateChecker.compareVersions("1.22.0", "1.21.0b2") > 0);
        assertTrue(UpdateChecker.compareVersions("1.21.1", "1.21.0") > 0);
        assertEquals(0, UpdateChecker.compareVersions("1.21", "1.21.0"));
        assertTrue(UpdateChecker.compareVersions("2.0.0", "1.99.99") > 0);
    }

    @Test
    public void testCompareVersionsSuffixNumericOrder() {
        // b10 must be NEWER than b2 (numeric chunk compare, not lexicographic).
        assertTrue(UpdateChecker.compareVersions("1.21.0b10", "1.21.0b2") > 0);
        assertTrue(UpdateChecker.compareVersions("1.21.0b2", "1.21.0b10") < 0);
        assertTrue(UpdateChecker.compareVersions("1.21.0rc1", "1.21.0b10") > 0);
    }

    // ---- .cas round-trip: SaveSession -> SessionFromSender ----

    private static List<String> roundTrip(List<HolderOperation> ops) throws Exception {
        java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
        java.io.OutputStreamWriter w = new java.io.OutputStreamWriter(baos, "UTF-8");
        SaveSession.writeCasBody(w, ops);
        w.flush();
        String encoded = baos.toString("UTF-8");
        return SessionFromSender.parseSessionLines(new BufferedReader(new StringReader(encoded)));
    }

    private static HolderOperation op(String in, String out) {
        HolderOperation o = new HolderOperation();
        o.setStrInput(in);
        o.setStrOutput(out);
        return o;
    }

    @Test
    public void testCasRoundTripPreservesMultilineAndPrefixLikeInput() throws Exception {
        List<HolderOperation> ops = new ArrayList<>();
        ops.add(op("a:=1\nans> done", "ans> weird\nline2")); // input line starts with ans>
        ops.add(op("factor(x^2-1)", ""));                    // empty output
        ops.add(op("1+1", "2"));

        List<String> inputs = roundTrip(ops);
        assertEquals(Arrays.asList("a:=1\nans> done", "factor(x^2-1)", "1+1"), inputs);
    }

    @Test
    public void testCasRoundTripNullOutputAndNullInput() throws Exception {
        List<HolderOperation> ops = new ArrayList<>();
        ops.add(op("x^2", null));
        ops.add(op(null, "output only"));
        List<String> inputs = roundTrip(ops);
        assertEquals(2, inputs.size());
        assertEquals("x^2", inputs.get(0));
        assertEquals("", inputs.get(1));
    }

    @Test
    public void testParseSessionLinesLegacyAlternationStillWorks() throws Exception {
        String data = "line1\nignore_this_line\nline2\n";
        List<String> result = SessionFromSender.parseSessionLines(
                new BufferedReader(new StringReader(data)));
        assertEquals(Arrays.asList("line1", "line2"), result);
    }

    // ---- LatexExportHelper terminator escape ----

    @Test
    public void testLatexEscapeNeutralizesTerminator() {
        String escaped = LatexExportHelper.escapeForLstlisting("x \\end{lstlisting} y");
        assertTrue(escaped, !escaped.contains("\\end{lstlisting}"));
        assertTrue(escaped, escaped.contains("end listo"));
    }

    @Test
    public void testMarkdownEscapeNeutralizesFence() {
        String escaped = SessionShareHelper.escapeForCodeFence("a ``` b");
        assertTrue(escaped, !escaped.contains("```b") && escaped.contains("a ` ` ` b"));
    }

    // ---- Plot3DRenderer grid detection must validate run lengths ----

    private static String buildSurfaceFromPoints(double[][] pts) {
        StringBuilder sb = new StringBuilder("hypersurface(group[");
        for (int i = 0; i < pts.length; i++) {
            if (i > 0) sb.append(',');
            sb.append("point[").append(pts[i][0]).append(',')
              .append(pts[i][1]).append(',')
              .append(pts[i][2]).append(']');
        }
        sb.append("])");
        return sb.toString();
    }

    @Test
    public void testPlot3DGridRejectsInconsistentRuns() {
        // Points deliberately NOT a regular grid: first two share x=0 (run
        // length 2 divides n=6) but the stream is not column-major 2x3.
        double[][] pts = {
                {0, 0, 0}, {0, 1, 1}, {5, 9, 2}, {5, 8, 3}, {7, 7, 4}, {9, 6, 5}
        };
        Plot3DRenderer.Plot3DData data = Plot3DRenderer.parse(buildSurfaceFromPoints(pts));
        assertNull("non-grid point stream must be rejected, not rendered garbled", data);
    }

    @Test
    public void testPlot3DGridAcceptsColumnMajor() {
        // Column-major 3 rows x 2 cols: x runs of 3.
        double[][] pts = {
                {0, 0, 0}, {0, 1, 1}, {0, 2, 4},
                {1, 0, 1}, {1, 1, 2}, {1, 2, 5}
        };
        Plot3DRenderer.Plot3DData data = Plot3DRenderer.parse(buildSurfaceFromPoints(pts));
        assertTrue("regular column-major grid must parse", data != null);
        if (data != null) {
            assertEquals(3, data.rows);
            assertEquals(2, data.cols);
        }
    }

    @Test
    public void testPlot3DGridAcceptsRowMajorNonSquare() {
        // Row-major 2 rows x 3 cols: y runs of 3, x varies fastest.
        double[][] pts = {
                {0, 0, 0}, {1, 0, 1}, {2, 0, 4},
                {0, 1, 1}, {1, 1, 2}, {2, 1, 5}
        };
        Plot3DRenderer.Plot3DData data = Plot3DRenderer.parse(buildSurfaceFromPoints(pts));
        assertTrue("regular row-major grid must parse", data != null);
        if (data != null) {
            assertEquals(2, data.rows);
            assertEquals(3, data.cols);
        }
    }

    // ---- Session search still dedupes ----

    @Test
    public void testSearchStillWorks() {
        HolderOperation op = new HolderOperation();
        op.setStrInput("plot(sin(x))");
        op.setStrOutput("plot");
        List<String> m = SessionSearch.findMatches(
                Collections.singletonList(op), Collections.<String>emptyList(), "PLOT");
        assertEquals(1, m.size());
    }

    // ---- PlotRenderer finite-coordinate filter (polarity pin) ----

    @Test
    public void testPlotRendererAcceptsFiniteRejectsInfinite() {
        double[] real = PlotRenderer.parseCoordinate("-2.5");
        assertTrue(real != null);
        assertEquals(-2.5, real[0], 1e-12);

        double[] complex = PlotRenderer.parseCoordinate("1.5+2.5*i");
        assertTrue(complex != null);
        assertEquals(1.5, complex[0], 1e-12);
        assertEquals(2.5, complex[1], 1e-12);

        assertNull("overflow-to-infinity must be dropped", PlotRenderer.parseCoordinate("1e999"));
        assertNull("overflow-to-infinity complex must be dropped", PlotRenderer.parseCoordinate("1e999+1*i"));
    }

    // ---- .cas round trip keeps CR inside content ----

    @Test
    public void testCasRoundTripPreservesCarriageReturn() throws Exception {
        List<HolderOperation> ops = new ArrayList<>();
        ops.add(op("a\rb", "x\r\ny"));
        List<String> inputs = roundTrip(ops);
        assertEquals(1, inputs.size());
        assertEquals("a\rb", inputs.get(0));
    }

    @Test
    public void testLegacyFileStartingWithInPrefixLikeContentStaysLegacy() throws Exception {
        String data = "x^2\nin> y\n";
        List<String> result = SessionFromSender.parseSessionLines(
                new BufferedReader(new StringReader(data)));
        assertEquals(Arrays.asList("x^2"), result);
    }

    @Test
    public void testCompareVersionsHugeSegmentDoesNotOverflow() {
        assertTrue(UpdateChecker.compareVersions("1.9999999999.0", "1.22.0") > 0);
        assertTrue(UpdateChecker.compareVersions("1.022", "1.22") == 0);
    }
}
