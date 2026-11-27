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

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class MainActivityMobile extends Activity
{
    IntentFilter mesgFilter = new IntentFilter();
    BroadcastReceiver updateUIReceiver;
    private MediaPlayer mp=null;

    private final double RESCALER = 6.0;
    private final int NUM_DESCRIPTORS = 8;

    private List<Coord3D> data3D= new ArrayList<Coord3D>();
    private List<Coord2D> data2D= new ArrayList<Coord2D>();
    private boolean toggler = false;
    private ScatterPlotView chartPane = null;
    private Button shapeAnalyzerBtn = null;
    private boolean firstTime = true;
    int count =0;
    private String outputFileName = "unselectedShape.txt";
    private String selectedShapeLabel = "UNSELECTED";     // label written into the output file; set from the menu

    @Override
        protected void onCreate(Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            setContentView(R.layout.activity_main);

            shapeAnalyzerBtn = (Button)findViewById(R.id.btnShapeEllipticFourier);
            chartPane = (ScatterPlotView)findViewById(R.id.chartView);

            chartPane.setVisibility(View.GONE);
            shapeAnalyzerBtn.setVisibility(View.GONE);

            mesgFilter.addAction("sensordata_transmission");

            mp = MediaPlayer.create(this, R.raw.bleep1);

            updateUIReceiver = new BroadcastReceiver() {

                @Override
                public void onReceive(Context context, Intent intent) {
                    if(intent.getStringExtra(ListenerServiceFromWear.INITIALIZATION)!=null) {
                        if(mp != null)
                            mp.start();   // audio click to indicate start of measurements
                        count=0;
                    }
                    else {
                        data3D = intent.getParcelableArrayListExtra("vectors");
                        renderScatterPlot3D(data3D);
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                // hide the EFD button
                                shapeAnalyzerBtn.setVisibility(View.GONE);
                            }
                        });

                    }
                }
            };
            // the receiver is registered in onStart() and unregistered in onStop()
        }

    /**
     * Compute shape descriptors for sub-dimensioned scatter plot shape (via elliptic fourier analysis), and print out numeric results
     * @param v
     */
    public void doEllipticFourierShapeAnalysis(View v)
    {
        List<List<Double>> harmonics = displayEllipticFourierDescriptor(data2D);
        classifyShape(harmonics);
    }


    /**
     * Compute Elliptic Fourier(EF) descriptors for the current shape
     *
     * @param points    set of points in 2D space
     *
     * @return list of 4-tuples each representing one level of EF descriptor harmonic
     */
    private List<List<Double>> displayEllipticFourierDescriptor(List<Coord2D> points)
    {
        List<List<Double>> harmonics = new ArrayList<List<Double>>();
        List<Double> harmonic = null;

        int extent = points.size();
        double[] x = new double[extent];
        double[] y = new double[extent];

        for(int idx = 0; idx < extent; idx++){
            x[idx] = points.get(idx).getA();
            y[idx] = points.get(idx).getB();
        }

        EllipticFourierDesc efd = new EllipticFourierDesc(x,y,NUM_DESCRIPTORS);
        StringBuilder buff = new StringBuilder();
        for(int idx = 0; idx < NUM_DESCRIPTORS; idx++)
        {
            buff.append(efd.efd_ax[idx] + ",");
            buff.append(efd.efd_ay[idx] + ",");
            buff.append(efd.efd_bx[idx] + ",");
            buff.append(efd.efd_by[idx] + "\n");

            // cache this harmonic
            harmonic = new ArrayList<Double>(Arrays.asList(efd.efd_ax[idx],
                                                           efd.efd_ay[idx],
                                                           efd.efd_bx[idx],
                                                           efd.efd_by[idx]));
            harmonics.add(harmonic);
        }

        // Toast.makeText(this,buff.toString(),Toast.LENGTH_SHORT).show();      // --uncomment this if you want to display the set of 8 Elliptic Fourier descriptors

        writeToFile("\n"+selectedShapeLabel+":\n"+buff.toString(), outputFileName);   // comment this out if you don't need to write the EFD data to external storage

        return(harmonics);

    }

    private static final Constants.SHAPE_TYPE[] CANDIDATE_SHAPES = {
            Constants.SHAPE_TYPE.CIRCLE,
            Constants.SHAPE_TYPE.SQUARE,
            Constants.SHAPE_TYPE.TRIANGLE,
            Constants.SHAPE_TYPE.VEE,
            Constants.SHAPE_TYPE.LINE
    };

    /**
     * Compares the gesture's descriptors against every predefined template and shows the best match.
     * The work is tiny (a few templates x 8 harmonics), so it runs in a plain loop rather than a thread pool.
     */
    private void classifyShape(List<List<Double>> descriptors)
    {
        List<EllipticFourierDistanceMeasure.Distance> combinedMetrics = new ArrayList<EllipticFourierDistanceMeasure.Distance>();

        for(Constants.SHAPE_TYPE shape : CANDIDATE_SHAPES)
        {
            try {
                EllipticFourierDistanceMeasure comparator = new EllipticFourierDistanceMeasure(descriptors, shape);
                combinedMetrics.addAll(comparator.computeDistanceMetric());
            } catch(Exception ex) {
                android.util.Log.e("MainActivityMobile", "Distance computation failed for " + shape, ex);
            }
        }

        try {
            // identify the best match in the predefined gestures set
            Constants.SHAPE_TYPE classification = EllipticFourierDistanceMeasure.findBestMatch(combinedMetrics);
            Toast.makeText(this,"CLASSIFICATION : "+classification,Toast.LENGTH_LONG).show();
        } catch(Exception ex) {
            android.util.Log.e("MainActivityMobile", "Classification failed", ex);
        }
    }

    /**
     * Switches views between original 3D data and the dimensionality-reduced data
     * @param v
     */
    public void toggleViews(View v)
    {
        if(data3D.isEmpty()) {
            Toast.makeText(MainActivityMobile.this, "You must first generate motion data from wearable.",Toast.LENGTH_SHORT).show();
            return;
        }

        if(firstTime) {
            chartPane.setVisibility(View.VISIBLE);
            firstTime = false;
        }

        toggler = !toggler;

        if(toggler) {
            renderScatterPlot3D(this.data3D);
            return;
        }

        shapeAnalyzerBtn.setVisibility(View.VISIBLE);   // now enable Shape Descriptor button

        PCA pca = new PCA();
        pca.setup(this.data3D.size(), Coord3D.DIMENSIONALITY);

        for(Coord3D point : this.data3D)
        {
            double[] vector = new double[]{point.getX(), point.getY(), point.getZ()};
            pca.addSample(vector);
        }

        pca.computeBasis(2);    // compress data from 3D to 2D

        data2D.clear();
        for(Coord3D point : this.data3D)
        {
            double[] vector = pca.sampleToEigenSpace(new double[]{point.getX(), point.getY(), point.getZ()});
            Coord2D p = new Coord2D(vector[0], vector[1]);
            data2D.add(p);
        }

        renderScatterPlot2D(data2D);
    }

    /**
     * Plots set of points in a 3D space
     *
     * @param pointsIn3space
     */
    private void renderScatterPlot3D(List<Coord3D> pointsIn3space)
    {
        // the watch sends raw accelerometer readings (gravity included); PCA later removes the constant gravity offset by centring
        chartPane.setData3D(pointsIn3space, "Accelerometer Scatter Plot", "raw accelerometer readings (incl. gravity), centred",
                "X_accel", "Y_accel", "Z_accel");
    }


    /**
     * Plots a set of points on a 2D hyperplane
     *
     * @param pointsOnPlane
     */
    private void renderScatterPlot2D(List<Coord2D> pointsOnPlane)
    {
        chartPane.setData2D(pointsOnPlane, "Accelerometer Scatter Plot", "after PCA(SVD) 2D data compression (mean removed)",
                "PC1", "PC2");
    }

    @Override
    public void onStart()
    {
        super.onStart();
        // apps targeting API 34+ must say whether a runtime-registered receiver is exported, or registration throws.
        // NOT_EXPORTED: only this app (ListenerServiceFromWear) can send to it.
        if(Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            registerReceiver(updateUIReceiver, mesgFilter, Context.RECEIVER_NOT_EXPORTED);
        else
            registerReceiver(updateUIReceiver, mesgFilter);
    }

    @Override
    public void onStop() {
        unregisterReceiver(updateUIReceiver);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        if(mp != null) {
            mp.release();     // free the native audio resources held by the MediaPlayer
            mp = null;
        }
        super.onDestroy();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        // Inflate the menu; this adds items to the action bar if it is present.
        getMenuInflater().inflate(R.menu.main, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        // Handle action bar item clicks here. The action bar will
        // automatically handle clicks on the Home/Up button, so long
        // as you specify a parent activity in AndroidManifest.xml.
        // if/else rather than switch: since AGP 8, R.id values are not compile-time constants
        int id = item.getItemId();
        if (id == R.id.action_settings) {
            return true;
        } else if (id == R.id.action_circle) {
            selectShape(Constants.SHAPE_TYPE.CIRCLE);
            return true;
        } else if (id == R.id.action_square) {
            selectShape(Constants.SHAPE_TYPE.SQUARE);
            return true;
        } else if (id == R.id.action_triangle) {
            selectShape(Constants.SHAPE_TYPE.TRIANGLE);
            return true;
        } else if (id == R.id.action_vee) {
            selectShape(Constants.SHAPE_TYPE.VEE);
            return true;
        } else if (id == R.id.action_line) {
            selectShape(Constants.SHAPE_TYPE.LINE);
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    /** Sets both the output file and the label written into it for the shape chosen in the menu. */
    private void selectShape(Constants.SHAPE_TYPE shape)
    {
        selectedShapeLabel = shape.name();
        outputFileName = shape.name() + "_ShapeAnalysis_harmonics.txt";
    }

    /**
     * Saves the activity state so it can be restored, for example after
     * a device rotation.  For the demo we save the chart type and view point
     * which is enough to put the chart back as it was (since the data
     * cannot be edited in the demo).
     *
     * @param savedInstanceState  the bundle to store data into.
     *//*
    @Override
    public void onSaveInstanceState(Bundle savedInstanceState) {
        savedInstanceState.putInt(CHART_INDEX_KEY, 0);

        final ChartSurfaceView csv
                = (ChartSurfaceView) findViewById(R.id.chartView);
        ViewPoint3D vp = csv.getChart().getViewPoint();
        savedInstanceState.putParcelable(VIEW_POINT_KEY, vp);
        super.onSaveInstanceState(savedInstanceState);
    }
*/
    /**
     * Handles restoring the activity to its previous state, for example after
     * a device rotation.
     * For this application, I've constrained the display to Portait mode in the manifest, so no need for this method.
     *
     * @param savedInstanceState  the bundle to retrieve data from.
     */
    /*
    @Override
    protected void onRestoreInstanceState(Bundle savedInstanceState) {
        super.onRestoreInstanceState(savedInstanceState);
        updateScatterPlot(0,0,0);
        final ChartSurfaceView csv
                = (ChartSurfaceView) findViewById(R.id.chartView);
        ViewPoint3D viewPoint
                = savedInstanceState.getParcelable(VIEW_POINT_KEY);
        csv.getChart().setViewPoint(viewPoint);
    }
  */

    /**
     * Writes the EFD harmonics information to external storage for later analysis
     *
     * @param data      the EFD harmonics info (4-tuples)
     * @param filename  name of output file
     */
    private void writeToFile(String data, String filename) {
        try {
            // app-specific external storage: no permission needed, and works under scoped storage (Android 10+).
            // Location: Android/data/com.dmt.gestureproject_1/files/GESTURES/
            File myDir = new File(getExternalFilesDir(null), "GESTURES");
            if(!myDir.exists() && !myDir.mkdirs())
            {
                android.util.Log.e("Exception", "******* Could not create output directory: " + myDir);
                return;
            }

            FileOutputStream  outputStream = new FileOutputStream (new File(myDir.getAbsolutePath().toString()+"/"+filename), true);
            outputStream.write(data.getBytes());
            outputStream.close();

        }
        catch (IOException e) {
            android.util.Log.e("Exception", "******* File write failed: "+e.toString());
        }
    }

}
