package org.kde.necessitas.mucephi.android_xcas;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Plot3DRenderer {

    private static final Pattern POINT_PATTERN = Pattern.compile("point\\[(-?[\\d.eE+]+),(-?[\\d.eE+]+),(-?[\\d.eE+]+)\\]");

    public static boolean is3DPlotResult(String result) {
        if (result == null) return false;
        return result.contains("hypersurface(group[");
    }

    /**
     * Parsed, view-independent representation of a 3D surface. The projection
     * (which depends on the viewing angles and zoom) is computed per render.
     */
    public static class Plot3DData {
        public final List<double[]> points = new ArrayList<>();
        public boolean[] valid;
        public int rows;
        public int cols;
        public double minX, maxX, minY, maxY, minZ, maxZ;
        public double cx, cy, cz;
        public double rangeX, rangeY, rangeZ;
    }

    /**
     * Parses a Giac 3D surface result into view-independent data, or returns
     * {@code null} if the result cannot be interpreted as a plottable surface.
     */
    public static Plot3DData parse(String result) {
        if (!is3DPlotResult(result)) return null;

        List<double[]> points = parsePoints3D(result);
        if (points.isEmpty()) return null;

        int[] grid = detectGrid(points);
        int rows = grid[0];
        int cols = grid[1];
        if (rows < 2 || cols < 2) return null;

        Plot3DData data = new Plot3DData();
        data.points.addAll(points);
        data.rows = rows;
        data.cols = cols;
        data.valid = new boolean[points.size()];

        data.minX = Double.MAX_VALUE;
        data.maxX = -Double.MAX_VALUE;
        data.minY = Double.MAX_VALUE;
        data.maxY = -Double.MAX_VALUE;
        data.minZ = Double.MAX_VALUE;
        data.maxZ = -Double.MAX_VALUE;

        for (int i = 0; i < points.size(); i++) {
            double[] p = points.get(i);
            if (Double.isNaN(p[0]) || Double.isNaN(p[1]) || Double.isNaN(p[2]) ||
                    Double.isInfinite(p[0]) || Double.isInfinite(p[1]) || Double.isInfinite(p[2])) {
                data.valid[i] = false;
                continue;
            }
            data.valid[i] = true;
            data.minX = Math.min(data.minX, p[0]);
            data.maxX = Math.max(data.maxX, p[0]);
            data.minY = Math.min(data.minY, p[1]);
            data.maxY = Math.max(data.maxY, p[1]);
            data.minZ = Math.min(data.minZ, p[2]);
            data.maxZ = Math.max(data.maxZ, p[2]);
        }

        if (data.minX == Double.MAX_VALUE) return null;

        data.cx = (data.minX + data.maxX) / 2;
        data.cy = (data.minY + data.maxY) / 2;
        data.cz = (data.minZ + data.maxZ) / 2;
        data.rangeX = data.maxX - data.minX;
        data.rangeY = data.maxY - data.minY;
        data.rangeZ = data.maxZ - data.minZ;
        if (data.rangeX == 0) data.rangeX = 1;
        if (data.rangeY == 0) data.rangeY = 1;
        if (data.rangeZ == 0) data.rangeZ = 1;

        return data;
    }

    /**
     * Convenience renderer with a default viewing angle.
     */
    public static Bitmap renderPlot3D(String result, int width, int height) {
        Plot3DData data = parse(result);
        if (data == null) return null;
        return render(data, width, height, 25f, 40f, 1f);
    }

    /**
     * Renders the surface with the given elevation ({@code angleX}) and
     * azimuth ({@code angleZ}) in degrees, scaled by {@code zoom}.
     */
    public static Bitmap render(Plot3DData data, int width, int height,
                                float angleX, float angleZ, float zoom) {
        if (data == null || width <= 0 || height <= 0) return null;

        try {
            List<double[]> points = data.points;
            int rows = data.rows;
            int cols = data.cols;
            boolean[] valid = data.valid;

            Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);

            Paint bgPaint = new Paint();
            bgPaint.setShader(new LinearGradient(0, 0, 0, height,
                    Color.rgb(250, 252, 255), Color.rgb(220, 228, 242), Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, bgPaint);

            double angleXr = Math.toRadians(angleX);
            double angleZr = Math.toRadians(angleZ);

            double cosZ = Math.cos(angleZr), sinZ = Math.sin(angleZr);
            double cosX = Math.cos(angleXr), sinX = Math.sin(angleXr);

            float[][] rawProj = new float[points.size()][2];
            double[] depths = new double[points.size()];

            float projMinX = Float.MAX_VALUE, projMaxX = -Float.MAX_VALUE;
            float projMinY = Float.MAX_VALUE, projMaxY = -Float.MAX_VALUE;

            for (int i = 0; i < points.size(); i++) {
                if (!valid[i]) continue;
                double[] p = points.get(i);
                double[] rot = rotatePoint(p, data.cx, data.cy, data.cz,
                        data.rangeX, data.rangeY, data.rangeZ, cosZ, sinZ, cosX, sinX);
                rawProj[i][0] = (float) rot[0];
                rawProj[i][1] = (float) rot[2];
                depths[i] = rot[1];
                projMinX = Math.min(projMinX, rawProj[i][0]);
                projMaxX = Math.max(projMaxX, rawProj[i][0]);
                projMinY = Math.min(projMinY, rawProj[i][1]);
                projMaxY = Math.max(projMaxY, rawProj[i][1]);
            }

            float projRangeX = projMaxX - projMinX;
            float projRangeY = projMaxY - projMinY;
            if (projRangeX == 0) projRangeX = 1;
            if (projRangeY == 0) projRangeY = 1;

            float margin = 0.12f;
            float usableW = width * (1 - 2 * margin);
            float usableH = height * (1 - 2 * margin);
            float fitScale = Math.min(usableW / projRangeX, usableH / projRangeY);
            fitScale *= zoom;

            float projCX = (projMinX + projMaxX) / 2f;
            float projCY = (projMinY + projMaxY) / 2f;

            float[][] projected = new float[points.size()][2];
            for (int i = 0; i < points.size(); i++) {
                if (!valid[i]) continue;
                projected[i][0] = width / 2f + (rawProj[i][0] - projCX) * fitScale;
                projected[i][1] = height / 2f - (rawProj[i][1] - projCY) * fitScale;
            }

            drawFloorGrid(canvas, data, cosZ, sinZ, cosX, sinX, projCX, projCY, fitScale, width, height);
            drawFloorShadow(canvas, points, valid, rows, cols, data.minZ,
                    data, cosZ, sinZ, cosX, sinX, projCX, projCY, fitScale, width, height);

            List<int[]> quads = new ArrayList<>();
            double maxEdgeZ = data.rangeZ * 3.0;
            for (int i = 0; i < rows - 1; i++) {
                for (int j = 0; j < cols - 1; j++) {
                    int i0 = i * cols + j;
                    int i1 = i * cols + j + 1;
                    int i2 = (i + 1) * cols + j + 1;
                    int i3 = (i + 1) * cols + j;
                    if (i3 >= points.size()) continue;
                    if (!valid[i0] || !valid[i1] || !valid[i2] || !valid[i3]) continue;

                    double z0 = points.get(i0)[2], z1 = points.get(i1)[2];
                    double z2 = points.get(i2)[2], z3 = points.get(i3)[2];
                    if (Math.abs(z1 - z0) > maxEdgeZ || Math.abs(z3 - z0) > maxEdgeZ ||
                            Math.abs(z2 - z1) > maxEdgeZ || Math.abs(z2 - z3) > maxEdgeZ) {
                        continue;
                    }

                    quads.add(new int[]{i0, i1, i2, i3});
                }
            }

            Collections.sort(quads, new Comparator<int[]>() {
                @Override
                public int compare(int[] a, int[] b) {
                    double da = (depths[a[0]] + depths[a[1]] + depths[a[2]] + depths[a[3]]) / 4.0;
                    double db = (depths[b[0]] + depths[b[1]] + depths[b[2]] + depths[b[3]]) / 4.0;
                    return Double.compare(da, db);
                }
            });

            double keyLightX = -0.35, keyLightY = -0.55, keyLightZ = 0.75;
            double keyLen = Math.sqrt(keyLightX * keyLightX + keyLightY * keyLightY + keyLightZ * keyLightZ);
            keyLightX /= keyLen;
            keyLightY /= keyLen;
            keyLightZ /= keyLen;

            double fillLightX = 0.5, fillLightY = -0.3, fillLightZ = 0.4;
            double fillLen = Math.sqrt(fillLightX * fillLightX + fillLightY * fillLightY + fillLightZ * fillLightZ);
            fillLightX /= fillLen;
            fillLightY /= fillLen;
            fillLightZ /= fillLen;

            double viewX = 0, viewY = -1, viewZ = 0.5;
            double viewLen = Math.sqrt(viewX * viewX + viewY * viewY + viewZ * viewZ);
            viewX /= viewLen;
            viewY /= viewLen;
            viewZ /= viewLen;

            Paint quadPaint = new Paint();
            quadPaint.setStyle(Paint.Style.FILL);
            quadPaint.setAntiAlias(true);

            Paint wirePaint = new Paint();
            wirePaint.setStyle(Paint.Style.STROKE);
            wirePaint.setStrokeWidth(0.3f);
            wirePaint.setAntiAlias(true);

            double numContours = 8;
            double contourInterval = data.rangeZ / numContours;

            for (int[] quad : quads) {
                double[] p0 = points.get(quad[0]);
                double[] p1 = points.get(quad[1]);
                double[] p3 = points.get(quad[3]);

                double ux = p1[0] - p0[0], uy = p1[1] - p0[1], uz = p1[2] - p0[2];
                double vx = p3[0] - p0[0], vy = p3[1] - p0[1], vz = p3[2] - p0[2];
                double nx = uy * vz - uz * vy;
                double ny = uz * vx - ux * vz;
                double nz = ux * vy - uy * vx;
                double nLen = Math.sqrt(nx * nx + ny * ny + nz * nz);
                if (nLen > 1e-12) {
                    nx /= nLen;
                    ny /= nLen;
                    nz /= nLen;
                }

                double viewDot = nx * viewX + ny * viewY + nz * viewZ;
                if (viewDot < -0.15) continue;

                double keyDiffuse = Math.abs(nx * keyLightX + ny * keyLightY + nz * keyLightZ);
                double fillDiffuse = Math.abs(nx * fillLightX + ny * fillLightY + nz * fillLightZ);

                double hx = keyLightX + viewX, hy = keyLightY + viewY, hz = keyLightZ + viewZ;
                double hLen = Math.sqrt(hx * hx + hy * hy + hz * hz);
                double specular = 0;
                if (hLen > 1e-12) {
                    hx /= hLen;
                    hy /= hLen;
                    hz /= hLen;
                    double spec = Math.abs(nx * hx + ny * hy + nz * hz);
                    specular = Math.pow(spec, 40) * 0.5;
                }

                double ambient = 0.25;
                double intensity = ambient + 0.50 * keyDiffuse + 0.18 * fillDiffuse + specular;
                intensity = Math.max(0, Math.min(1.3, intensity));

                double avgZ = (p0[2] + p1[2] + points.get(quad[2])[2] + p3[2]) / 4.0;
                double zNorm = (avgZ - data.minZ) / data.rangeZ;

                int[] rgb = colormap(zNorm);
                int r = clamp((int) (rgb[0] * intensity));
                int g = clamp((int) (rgb[1] * intensity));
                int b = clamp((int) (rgb[2] * intensity));

                if (specular > 0.05) {
                    int specAdd = (int) (specular * 220);
                    r = clamp(r + specAdd);
                    g = clamp(g + specAdd);
                    b = clamp(b + specAdd);
                }

                quadPaint.setColor(Color.rgb(r, g, b));
                wirePaint.setColor(Color.argb(40, 0, 0, 0));

                Path path = new Path();
                path.moveTo(projected[quad[0]][0], projected[quad[0]][1]);
                path.lineTo(projected[quad[1]][0], projected[quad[1]][1]);
                path.lineTo(projected[quad[2]][0], projected[quad[2]][1]);
                path.lineTo(projected[quad[3]][0], projected[quad[3]][1]);
                path.close();

                canvas.drawPath(path, quadPaint);
                canvas.drawPath(path, wirePaint);
            }

            drawContourLines(canvas, points, valid, rows, cols, projected,
                    data.minZ, data.rangeZ, contourInterval, numContours);
            drawSilhouetteEdges(canvas, points, valid, rows, cols, projected, viewX, viewY, viewZ);

            drawAxes(canvas, data, cosZ, sinZ, cosX, sinX, projCX, projCY, fitScale, width, height);

            drawColorLegend(canvas, data.minZ, data.maxZ, width, height);

            return bitmap;

        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    private static void drawContourLines(Canvas canvas, List<double[]> points, boolean[] valid,
                                         int rows, int cols, float[][] projected,
                                         double minZ, double rangeZ, double contourInterval, double numContours) {
        if (contourInterval <= 0) return;

        Paint contourPaint = new Paint();
        contourPaint.setStyle(Paint.Style.STROKE);
        contourPaint.setStrokeWidth(1.2f);
        contourPaint.setAntiAlias(true);

        for (int c = 1; c < (int) numContours; c++) {
            double zLevel = minZ + c * contourInterval;
            double t = c / numContours;
            int[] rgb = colormap(t);
            contourPaint.setColor(Color.argb(100, clamp(rgb[0] / 2), clamp(rgb[1] / 2), clamp(rgb[2] / 2)));

            for (int i = 0; i < rows - 1; i++) {
                for (int j = 0; j < cols - 1; j++) {
                    int i0 = i * cols + j;
                    int i1 = i * cols + j + 1;
                    int i2 = (i + 1) * cols + j + 1;
                    int i3 = (i + 1) * cols + j;
                    if (i3 >= points.size()) continue;
                    if (!valid[i0] || !valid[i1] || !valid[i2] || !valid[i3]) continue;

                    drawContourQuad(canvas, points, projected, i0, i1, i2, i3, zLevel, contourPaint);
                }
            }
        }
    }

    private static void drawContourQuad(Canvas canvas, List<double[]> points, float[][] projected,
                                        int i0, int i1, int i2, int i3,
                                        double zLevel, Paint paint) {
        float[] c0 = crossing(points, projected, i0, i1, zLevel);
        float[] c1 = crossing(points, projected, i1, i2, zLevel);
        float[] c2 = crossing(points, projected, i2, i3, zLevel);
        float[] c3 = crossing(points, projected, i3, i0, zLevel);

        List<float[]> pts = new ArrayList<>();
        if (c0 != null) pts.add(c0);
        if (c1 != null) pts.add(c1);
        if (c2 != null) pts.add(c2);
        if (c3 != null) pts.add(c3);

        for (int k = 0; k + 1 < pts.size(); k += 2) {
            float[] a = pts.get(k);
            float[] b = pts.get(k + 1);
            canvas.drawLine(a[0], a[1], b[0], b[1], paint);
        }
    }

    private static float[] crossing(List<double[]> points, float[][] projected,
                                    int a, int b, double zLevel) {
        double za = points.get(a)[2];
        double zb = points.get(b)[2];
        if ((za - zLevel) * (zb - zLevel) >= 0) return null;

        double t = (zLevel - za) / (zb - za);
        if (t < 0 || t > 1) return null;

        return new float[]{
                (float) (projected[a][0] + t * (projected[b][0] - projected[a][0])),
                (float) (projected[a][1] + t * (projected[b][1] - projected[a][1]))
        };
    }

    private static void drawSilhouetteEdges(Canvas canvas, List<double[]> points, boolean[] valid,
                                            int rows, int cols, float[][] projected,
                                            double viewX, double viewY, double viewZ) {
        Paint silPaint = new Paint();
        silPaint.setColor(Color.argb(160, 30, 30, 50));
        silPaint.setStyle(Paint.Style.STROKE);
        silPaint.setStrokeWidth(1.8f);
        silPaint.setAntiAlias(true);

        for (int i = 0; i < rows - 1; i++) {
            for (int j = 0; j < cols - 1; j++) {
                int i0 = i * cols + j;
                int i1 = i * cols + j + 1;
                int i2 = (i + 1) * cols + j + 1;
                int i3 = (i + 1) * cols + j;
                if (i3 >= points.size()) continue;
                if (!valid[i0] || !valid[i1] || !valid[i2] || !valid[i3]) continue;

                double[] p0 = points.get(i0);
                double[] p1 = points.get(i1);
                double[] p3 = points.get(i3);

                double ux = p1[0] - p0[0], uy = p1[1] - p0[1], uz = p1[2] - p0[2];
                double vx = p3[0] - p0[0], vy = p3[1] - p0[1], vz = p3[2] - p0[2];
                double nx = uy * vz - uz * vy;
                double ny = uz * vx - ux * vz;
                double nz = ux * vy - uy * vx;
                double nLen = Math.sqrt(nx * nx + ny * ny + nz * nz);
                if (nLen < 1e-12) continue;
                nx /= nLen;
                ny /= nLen;
                nz /= nLen;

                double dot = nx * viewX + ny * viewY + nz * viewZ;
                if (Math.abs(dot) < 0.12) {
                    Path path = new Path();
                    path.moveTo(projected[i0][0], projected[i0][1]);
                    path.lineTo(projected[i1][0], projected[i1][1]);
                    path.lineTo(projected[i2][0], projected[i2][1]);
                    path.lineTo(projected[i3][0], projected[i3][1]);
                    path.close();
                    canvas.drawPath(path, silPaint);
                }
            }
        }
    }

    private static double[] rotatePoint(double[] p, double cx, double cy, double cz,
                                        double rangeX, double rangeY, double rangeZ,
                                        double cosZ, double sinZ, double cosX, double sinX) {
        double nx = (p[0] - cx) / rangeX;
        double ny = (p[1] - cy) / rangeY;
        double nz = (p[2] - cz) / rangeZ;

        double rx = nx * cosZ - ny * sinZ;
        double ry = nx * sinZ + ny * cosZ;
        double rz = nz;

        double py = ry * cosX - rz * sinX;
        double pz = ry * sinX + rz * cosX;

        return new double[]{rx, py, pz};
    }

    private static int[] colormap(double t) {
        t = Math.max(0, Math.min(1, t));

        int[][] stops = {
                {68, 1, 84},
                {59, 82, 139},
                {33, 145, 140},
                {94, 201, 98},
                {253, 231, 37},
        };

        double seg = t * (stops.length - 1);
        int idx = (int) seg;
        if (idx >= stops.length - 1) idx = stops.length - 2;
        double frac = seg - idx;

        int r = (int) (stops[idx][0] + (stops[idx + 1][0] - stops[idx][0]) * frac);
        int g = (int) (stops[idx][1] + (stops[idx + 1][1] - stops[idx][1]) * frac);
        int b = (int) (stops[idx][2] + (stops[idx + 1][2] - stops[idx][2]) * frac);
        return new int[]{r, g, b};
    }

    private static void drawFloorGrid(Canvas canvas, Plot3DData data,
                                      double cosZ, double sinZ, double cosX, double sinX,
                                      float projCX, float projCY, float fitScale, int width, int height) {

        Paint gridPaint = new Paint();
        gridPaint.setColor(Color.argb(35, 100, 100, 130));
        gridPaint.setStrokeWidth(0.8f);
        gridPaint.setAntiAlias(true);

        Paint gridLabelPaint = new Paint();
        gridLabelPaint.setColor(Color.argb(120, 80, 80, 100));
        gridLabelPaint.setTextSize(Math.max(8, height / 45f));
        gridLabelPaint.setAntiAlias(true);

        int n = 6;
        for (int i = 0; i <= n; i++) {
            double frac = (double) i / n;
            double xVal = data.minX + frac * data.rangeX;
            float[] a = projectToFit(new double[]{xVal, data.minY, data.minZ}, data, cosZ, sinZ, cosX, sinX, projCX, projCY, fitScale, width, height);
            float[] b = projectToFit(new double[]{xVal, data.maxY, data.minZ}, data, cosZ, sinZ, cosX, sinX, projCX, projCY, fitScale, width, height);
            canvas.drawLine(a[0], a[1], b[0], b[1], gridPaint);

            double yVal = data.minY + frac * data.rangeY;
            float[] c = projectToFit(new double[]{data.minX, yVal, data.minZ}, data, cosZ, sinZ, cosX, sinX, projCX, projCY, fitScale, width, height);
            float[] d = projectToFit(new double[]{data.maxX, yVal, data.minZ}, data, cosZ, sinZ, cosX, sinX, projCX, projCY, fitScale, width, height);
            canvas.drawLine(c[0], c[1], d[0], d[1], gridPaint);

            canvas.drawText(formatTick(xVal), a[0] - 8, a[1] + 12, gridLabelPaint);
            canvas.drawText(formatTick(yVal), c[0] - 24, c[1] + 10, gridLabelPaint);
        }
    }

    private static void drawFloorShadow(Canvas canvas, List<double[]> points, boolean[] valid,
                                        int rows, int cols, double minZ,
                                        Plot3DData data,
                                        double cosZ, double sinZ, double cosX, double sinX,
                                        float projCX, float projCY, float fitScale, int width, int height) {

        Paint shadowPaint = new Paint();
        shadowPaint.setColor(Color.argb(25, 40, 40, 60));
        shadowPaint.setStyle(Paint.Style.FILL);
        shadowPaint.setAntiAlias(true);

        int step = Math.max(1, Math.min(rows, cols) / 12);

        for (int i = 0; i < rows - step; i += step) {
            for (int j = 0; j < cols - step; j += step) {
                int i0 = i * cols + j;
                int i1 = i * cols + j + step;
                int i2 = (i + step) * cols + j + step;
                int i3 = (i + step) * cols + j;
                if (i3 >= points.size()) continue;
                if (!valid[i0] || !valid[i1] || !valid[i2] || !valid[i3]) continue;

                double[] s0 = {points.get(i0)[0], points.get(i0)[1], minZ};
                double[] s1 = {points.get(i1)[0], points.get(i1)[1], minZ};
                double[] s2 = {points.get(i2)[0], points.get(i2)[1], minZ};
                double[] s3 = {points.get(i3)[0], points.get(i3)[1], minZ};

                float[] p0 = projectToFit(s0, data, cosZ, sinZ, cosX, sinX, projCX, projCY, fitScale, width, height);
                float[] p1 = projectToFit(s1, data, cosZ, sinZ, cosX, sinX, projCX, projCY, fitScale, width, height);
                float[] p2 = projectToFit(s2, data, cosZ, sinZ, cosX, sinX, projCX, projCY, fitScale, width, height);
                float[] p3 = projectToFit(s3, data, cosZ, sinZ, cosX, sinX, projCX, projCY, fitScale, width, height);

                Path path = new Path();
                path.moveTo(p0[0], p0[1]);
                path.lineTo(p1[0], p1[1]);
                path.lineTo(p2[0], p2[1]);
                path.lineTo(p3[0], p3[1]);
                path.close();
                canvas.drawPath(path, shadowPaint);
            }
        }
    }

    private static void drawAxes(Canvas canvas, Plot3DData data,
                                 double cosZ, double sinZ, double cosX, double sinX,
                                 float projCX, float projCY, float fitScale, int width, int height) {

        double minX = data.minX, maxX = data.maxX;
        double minY = data.minY, maxY = data.maxY;
        double minZ = data.minZ, maxZ = data.maxZ;

        Paint axisPaint = new Paint();
        axisPaint.setStrokeWidth(2.5f);
        axisPaint.setAntiAlias(true);

        Paint labelPaint = new Paint();
        labelPaint.setColor(Color.rgb(50, 50, 50));
        labelPaint.setTextSize(Math.max(12, height / 26f));
        labelPaint.setAntiAlias(true);
        labelPaint.setFakeBoldText(true);

        Paint tickPaint = new Paint();
        tickPaint.setColor(Color.rgb(90, 90, 90));
        tickPaint.setTextSize(Math.max(9, height / 38f));
        tickPaint.setAntiAlias(true);

        int[] axisColors = {Color.rgb(200, 40, 40), Color.rgb(40, 150, 40), Color.rgb(40, 40, 200)};
        String[] axisLabels = {"x", "y", "z"};

        double[][] axisStart = {
                {minX, minY, minZ},
                {minX, minY, minZ},
                {minX, minY, minZ},
        };
        double[][] axisEnd = {
                {maxX, minY, minZ},
                {minX, maxY, minZ},
                {minX, minY, maxZ},
        };

        for (int a = 0; a < 3; a++) {
            axisPaint.setColor(axisColors[a]);
            float[] p1 = projectToFit(axisStart[a], data, cosZ, sinZ, cosX, sinX, projCX, projCY, fitScale, width, height);
            float[] p2 = projectToFit(axisEnd[a], data, cosZ, sinZ, cosX, sinX, projCX, projCY, fitScale, width, height);
            canvas.drawLine(p1[0], p1[1], p2[0], p2[1], axisPaint);

            float dx = p2[0] - p1[0];
            float dy = p2[1] - p1[1];
            float len = (float) Math.sqrt(dx * dx + dy * dy);
            if (len > 1) {
                dx /= len;
                dy /= len;
                float arrowSize = 9;
                Path arrow = new Path();
                arrow.moveTo(p2[0], p2[1]);
                arrow.lineTo(p2[0] - arrowSize * dx + arrowSize * 0.4f * dy,
                        p2[1] - arrowSize * dy - arrowSize * 0.4f * dx);
                arrow.lineTo(p2[0] - arrowSize * dx - arrowSize * 0.4f * dy,
                        p2[1] - arrowSize * dy + arrowSize * 0.4f * dx);
                arrow.close();
                canvas.drawPath(arrow, axisPaint);
            }

            canvas.drawText(axisLabels[a], p2[0] + 8, p2[1] - 8, labelPaint);
        }

        int numTicks = 4;
        for (int t = 0; t <= numTicks; t++) {
            double frac = (double) t / numTicks;

            double xVal = minX + frac * data.rangeX;
            float[] tp = projectToFit(new double[]{xVal, minY, minZ}, data, cosZ, sinZ, cosX, sinX, projCX, projCY, fitScale, width, height);
            axisPaint.setColor(axisColors[0]);
            canvas.drawLine(tp[0], tp[1] - 4, tp[0], tp[1] + 4, axisPaint);
            canvas.drawText(formatTick(xVal), tp[0] - 10, tp[1] + 16, tickPaint);

            double yVal = minY + frac * data.rangeY;
            float[] tp2 = projectToFit(new double[]{minX, yVal, minZ}, data, cosZ, sinZ, cosX, sinX, projCX, projCY, fitScale, width, height);
            axisPaint.setColor(axisColors[1]);
            canvas.drawLine(tp2[0] - 4, tp2[1], tp2[0] + 4, tp2[1], axisPaint);
            canvas.drawText(formatTick(yVal), tp2[0] - 22, tp2[1] + 14, tickPaint);

            double zVal = minZ + frac * data.rangeZ;
            float[] tp3 = projectToFit(new double[]{minX, minY, zVal}, data, cosZ, sinZ, cosX, sinX, projCX, projCY, fitScale, width, height);
            axisPaint.setColor(axisColors[2]);
            canvas.drawLine(tp3[0] - 4, tp3[1], tp3[0] + 4, tp3[1], axisPaint);
            canvas.drawText(formatTick(zVal), tp3[0] - 34, tp3[1] + 4, tickPaint);
        }
    }

    private static void drawColorLegend(Canvas canvas, double minZ, double maxZ, int width, int height) {
        float legendX = width - 28;
        float legendTop = height * 0.15f;
        float legendBottom = height * 0.85f;
        float legendWidth = 13;

        Paint legendPaint = new Paint();
        legendPaint.setAntiAlias(true);

        int steps = 64;
        float stepH = (legendBottom - legendTop) / steps;
        for (int i = 0; i < steps; i++) {
            double t = 1.0 - (double) i / (steps - 1);
            int[] rgb = colormap(t);
            legendPaint.setColor(Color.rgb(rgb[0], rgb[1], rgb[2]));
            canvas.drawRect(legendX, legendTop + i * stepH, legendX + legendWidth, legendTop + (i + 1) * stepH + 1, legendPaint);
        }

        Paint borderPaint = new Paint();
        borderPaint.setColor(Color.rgb(120, 120, 120));
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(1);
        canvas.drawRect(legendX, legendTop, legendX + legendWidth, legendBottom, borderPaint);

        Paint textPaint = new Paint();
        textPaint.setColor(Color.rgb(60, 60, 60));
        textPaint.setTextSize(Math.max(9, height / 40f));
        textPaint.setAntiAlias(true);

        canvas.drawText(formatTick(maxZ), legendX - 6, legendTop - 4, textPaint);
        canvas.drawText(formatTick(minZ), legendX - 6, legendBottom + 14, textPaint);
        double midZ = (minZ + maxZ) / 2;
        canvas.drawText(formatTick(midZ), legendX - 6, (legendTop + legendBottom) / 2 + 4, textPaint);
    }

    private static String formatTick(double val) {
        if (Math.abs(val) < 1e-10) return "0";
        if (Math.abs(val) >= 1000 || (Math.abs(val) < 0.01 && val != 0)) {
            return String.format(java.util.Locale.ROOT, "%.1e", val);
        }
        if (val == Math.floor(val)) return String.valueOf((long) val);
        return String.format(java.util.Locale.ROOT, "%.2f", val);
    }

    private static float[] projectToFit(double[] p, Plot3DData data,
                                        double cosZ, double sinZ, double cosX, double sinX,
                                        float projCX, float projCY, float fitScale, int width, int height) {
        double[] rot = rotatePoint(p, data.cx, data.cy, data.cz,
                data.rangeX, data.rangeY, data.rangeZ, cosZ, sinZ, cosX, sinX);
        float screenX = width / 2f + (float) (rot[0] - projCX) * fitScale;
        float screenY = height / 2f - (float) (rot[2] - projCY) * fitScale;
        return new float[]{screenX, screenY};
    }

    private static int[] detectGrid(List<double[]> points) {
        if (points.isEmpty()) return new int[]{0, 0};

        int n = points.size();

        double firstX = points.get(0)[0];
        double firstY = points.get(0)[1];

        int sameX = 1;
        for (int i = 1; i < n; i++) {
            if (Math.abs(points.get(i)[0] - firstX) < 1e-9) {
                sameX++;
            } else {
                break;
            }
        }

        int sameY = 1;
        for (int i = 1; i < n; i++) {
            if (Math.abs(points.get(i)[1] - firstY) < 1e-9) {
                sameY++;
            } else {
                break;
            }
        }

        if (sameX > 1 && n % sameX == 0 && isColumnMajor(points, sameX)) {
            // Column-major ordering: sameX consecutive points share an x value,
            // so sameX is the number of rows.
            return new int[]{sameX, n / sameX};
        }
        if (sameY > 1 && n % sameY == 0 && isRowMajor(points, sameY)) {
            // Row-major ordering: sameY consecutive points share a y value,
            // so sameY is the number of columns.
            return new int[]{n / sameY, sameY};
        }

        int sq = (int) Math.sqrt(n);
        if (sq * sq == n && (isColumnMajor(points, sq) || isRowMajor(points, sq))) {
            return new int[]{sq, sq};
        }

        for (int r = sq; r >= 2; r--) {
            if (n % r == 0 && isColumnMajor(points, r)) {
                return new int[]{r, n / r};
            }
        }
        for (int r = sq; r >= 2; r--) {
            if (n % r == 0 && isRowMajor(points, r)) {
                return new int[]{n / r, r};
            }
        }

        return new int[]{0, 0};
    }

    /** True iff points walk x slowly: every block of {@code block} consecutive
     *  points shares one x, and consecutive blocks have different x. */
    private static boolean isColumnMajor(List<double[]> points, int block) {
        if (block <= 0 || points.size() % block != 0) return false;
        double prevBlockX = Double.NaN;
        for (int b = 0; b < points.size(); b += block) {
            double blockX = points.get(b)[0];
            for (int i = b + 1; i < b + block; i++) {
                if (Math.abs(points.get(i)[0] - blockX) >= 1e-9) return false;
            }
            if (!Double.isNaN(prevBlockX) && Math.abs(blockX - prevBlockX) < 1e-9) return false;
            prevBlockX = blockX;
        }
        return true;
    }

    private static boolean isRowMajor(List<double[]> points, int block) {
        if (block <= 0 || points.size() % block != 0) return false;
        double prevBlockY = Double.NaN;
        for (int b = 0; b < points.size(); b += block) {
            double blockY = points.get(b)[1];
            for (int i = b + 1; i < b + block; i++) {
                if (Math.abs(points.get(i)[1] - blockY) >= 1e-9) return false;
            }
            if (!Double.isNaN(prevBlockY) && Math.abs(blockY - prevBlockY) < 1e-9) return false;
            prevBlockY = blockY;
        }
        return true;
    }

    private static int clamp(int v) {
        return Math.max(0, Math.min(255, v));
    }

    private static List<double[]> parsePoints3D(String result) {
        List<double[]> points = new ArrayList<>();
        Matcher m = POINT_PATTERN.matcher(result);
        while (m.find()) {
            try {
                double x = Double.parseDouble(m.group(1));
                double y = Double.parseDouble(m.group(2));
                double z = Double.parseDouble(m.group(3));
                points.add(new double[]{x, y, z});
            } catch (NumberFormatException e) {
                // skip
            }
        }
        return points;
    }
}
