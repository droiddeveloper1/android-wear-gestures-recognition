/*
 * Copyright (c) 2014-2015, Oke Uwechue. All Rights Reserved.
 *
 * This file is part of Android Wear Gesture Recognizer.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.dmt.gestureproject_1;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * Minimal scatter plot drawn with Canvas (replaces the closed-source OrsonCharts library).
 *
 * In 3D mode the points are shown as an orthographic projection that can be rotated by dragging and zoomed
 * by pinching. In 2D mode the points are drawn flat on their two axes. The plot always auto-fits the data,
 * so no zoom-to-fit step is needed after layout changes. Points are joined in capture order, so the
 * gesture's path is visible.
 */
public class ScatterPlotView extends View
{
    private final List<double[]> points = new ArrayList<double[]>();   // centred {x, y, z}
    private boolean threeD = true;
    private String title = "", subtitle = "";
    private String[] axisLabels = {"X", "Y", "Z"};

    private float yaw = 0.6f, pitch = -0.4f;    // radians; 3D view orientation
    private float zoom = 1.0f;
    private float lastTouchX, lastTouchY;
    private final ScaleGestureDetector scaleDetector;

    private final Paint pointPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pathPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint axisPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public ScatterPlotView(Context context, AttributeSet attrs)
    {
        super(context, attrs);
        float density = getResources().getDisplayMetrics().density;

        pointPaint.setColor(Color.rgb(0x1f, 0x6f, 0xd0));
        pathPaint.setColor(Color.argb(0x80, 0x1f, 0x6f, 0xd0));
        pathPaint.setStrokeWidth(1.5f * density);
        axisPaint.setColor(Color.GRAY);
        axisPaint.setStrokeWidth(1f * density);
        textPaint.setColor(Color.DKGRAY);
        textPaint.setTextSize(13f * density);

        scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector detector) {
                zoom = Math.max(0.2f, Math.min(10f, zoom * detector.getScaleFactor()));
                invalidate();
                return true;
            }
        });
    }

    /** Shows 3D points (rotatable). */
    public void setData3D(List<Coord3D> data, String title, String subtitle, String xLabel, String yLabel, String zLabel)
    {
        List<double[]> raw = new ArrayList<double[]>();
        for(Coord3D p : data)
            raw.add(new double[]{p.getX(), p.getY(), p.getZ()});
        setData(raw, true, title, subtitle, new String[]{xLabel, yLabel, zLabel});
    }

    /** Shows 2D points flat on their two axes. */
    public void setData2D(List<Coord2D> data, String title, String subtitle, String xLabel, String yLabel)
    {
        List<double[]> raw = new ArrayList<double[]>();
        for(Coord2D p : data)
            raw.add(new double[]{p.getA(), p.getB(), 0.0});
        setData(raw, false, title, subtitle, new String[]{xLabel, yLabel, ""});
    }

    private void setData(List<double[]> raw, boolean threeD, String title, String subtitle, String[] axisLabels)
    {
        this.threeD = threeD;
        this.title = title;
        this.subtitle = subtitle;
        this.axisLabels = axisLabels;
        this.zoom = 1.0f;

        // centre the data so rotation happens about its centroid
        double[] mean = new double[3];
        for(double[] p : raw)
            for(int i = 0; i < 3; i++)
                mean[i] += p[i] / raw.size();

        points.clear();
        for(double[] p : raw)
            points.add(new double[]{p[0] - mean[0], p[1] - mean[1], p[2] - mean[2]});

        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event)
    {
        scaleDetector.onTouchEvent(event);

        switch(event.getActionMasked())
        {
            case MotionEvent.ACTION_DOWN:
                lastTouchX = event.getX();
                lastTouchY = event.getY();
                return true;
            case MotionEvent.ACTION_MOVE:
                if(threeD && !scaleDetector.isInProgress() && event.getPointerCount() == 1)
                {
                    yaw += (event.getX() - lastTouchX) * 0.01f;
                    pitch += (event.getY() - lastTouchY) * 0.01f;
                    invalidate();
                }
                lastTouchX = event.getX();
                lastTouchY = event.getY();
                return true;
            default:
                return true;
        }
    }

    /** Projects a centred 3D point to 2D view coordinates (before scaling). */
    private float[] project(double[] p)
    {
        if(!threeD)
            return new float[]{(float) p[0], (float) p[1]};

        double cy = Math.cos(yaw), sy = Math.sin(yaw), cp = Math.cos(pitch), sp = Math.sin(pitch);
        double x1 =  cy * p[0] + sy * p[2];
        double z1 = -sy * p[0] + cy * p[2];
        double y1 =  cp * p[1] - sp * z1;
        return new float[]{(float) x1, (float) y1};
    }

    @Override
    protected void onDraw(Canvas canvas)
    {
        super.onDraw(canvas);
        canvas.drawColor(Color.WHITE);

        float density = getResources().getDisplayMetrics().density;
        float pad = 16f * density;
        float textLine = textPaint.getTextSize() * 1.4f;

        canvas.drawText(title, pad, pad + textLine * 0.7f, textPaint);
        canvas.drawText(subtitle, pad, pad + textLine * 1.7f, textPaint);

        if(points.isEmpty())
            return;

        float top = pad + textLine * 2.2f;
        float cx = getWidth() / 2f, cyc = top + (getHeight() - top) / 2f;

        // auto-fit: largest distance from the centroid fills the smaller half-dimension
        double maxRadius = 1e-9;
        for(double[] p : points)
            maxRadius = Math.max(maxRadius, Math.sqrt(p[0]*p[0] + p[1]*p[1] + p[2]*p[2]));
        float half = Math.min(getWidth(), getHeight() - top) / 2f - pad;
        float scale = (float) (half / maxRadius) * zoom;

        // axes through the centroid
        double[][] axisEnds = {{maxRadius, 0, 0}, {0, maxRadius, 0}, {0, 0, maxRadius}};
        int axes = threeD ? 3 : 2;
        for(int i = 0; i < axes; i++)
        {
            float[] e = project(axisEnds[i]);
            float ex = cx + e[0] * scale, ey = cyc - e[1] * scale;
            canvas.drawLine(cx, cyc, ex, ey, axisPaint);
            canvas.drawText(axisLabels[i], ex + 4f * density, ey, textPaint);
        }

        // path in capture order, then the points
        float radius = 3f * density;
        float prevX = 0f, prevY = 0f;
        for(int i = 0; i < points.size(); i++)
        {
            float[] q = project(points.get(i));
            float x = cx + q[0] * scale, y = cyc - q[1] * scale;
            if(i > 0)
                canvas.drawLine(prevX, prevY, x, y, pathPaint);
            prevX = x;
            prevY = y;
        }
        for(double[] p : points)
        {
            float[] q = project(p);
            canvas.drawCircle(cx + q[0] * scale, cyc - q[1] * scale, radius, pointPaint);
        }
    }
}
