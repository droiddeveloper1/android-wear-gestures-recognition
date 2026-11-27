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

import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Utility class for vector comparator (vector similarity calculations) on Elliptic Fourier datasets
 */
public class EllipticFourierDistanceMeasure
{

    private List<List<Double>> unclassifiedShapeDescriptors;    // set of unclassified descriptors
    private List<List<List<Double>>> referenceDescriptors;      // sets of known shape descriptors
    private Constants.SHAPE_TYPE referenceShapeType;

    public EllipticFourierDistanceMeasure(List<List<Double>> unclassifiedShapeDescriptors, Constants.SHAPE_TYPE referenceShapeType) throws Exception
    {
        this.unclassifiedShapeDescriptors = unclassifiedShapeDescriptors;
        this.referenceShapeType = referenceShapeType;

        switch(referenceShapeType){
            case CIRCLE:
                this.referenceDescriptors = Constants.DESCRIPTORS_CIRCLE;
                break;
            case SQUARE:
                this.referenceDescriptors = Constants.DESCRIPTORS_SQUARE;
                break;
            case TRIANGLE:
                this.referenceDescriptors = Constants.DESCRIPTORS_TRIANGLE;
                break;
            case VEE:
                this.referenceDescriptors = Constants.DESCRIPTORS_VEE;
                break;
            case LINE:
                this.referenceDescriptors = Constants.DESCRIPTORS_LINE;
                break;
            default:
                throw new Exception("undefined shape type");
        }
    }

    /**
     * Attempt to find the best match for the unclassified shape descriptors
     *
     * @param listOfDistanceMeasures
     *
     * @return
     */
    public static Constants.SHAPE_TYPE findBestMatch(List<Distance> listOfDistanceMeasures)
    {
        Constants.SHAPE_TYPE classification = Constants.SHAPE_TYPE.UNKNOWN;

        if(listOfDistanceMeasures == null || listOfDistanceMeasures.isEmpty())
            return(classification);

        // sort a copy so the caller's list is left untouched
        ArrayList<Distance> sortedList = new ArrayList<Distance>(listOfDistanceMeasures);

        Collections.sort(sortedList);

        Distance closestMatch = sortedList.get(0);

        classification = closestMatch.getShape();

        return(classification);
    }

    /** Index of the fundamental (first real) harmonic. Index 0 is the DC/centroid term, which PCA centring makes ~0. */
    private static final int FUNDAMENTAL = 1;

    /** Magnitudes below this are treated as zero (avoids dividing by rounding noise). */
    private static final double EPSILON = 1e-9;

    /** Number of starting points (evenly spaced around the fundamental) tried for the unclassified shape. Even, so PI is included. */
    private static final int START_POINT_STEPS = 72;

    /**
     * Computes a distance between the unclassified shape and each reference template of this shape type.
     *
     * Both descriptor sets are first normalized (see {@link #normalize}) so the comparison is invariant to
     * rotation, scale and starting point. The DC term (k=0) is dropped. Because PCA can return its axes with
     * arbitrary signs, the unclassified shape is also tried mirrored, and it is tried at several starting points;
     * the smallest distance is kept.
     *
     * Per harmonic, the distance is the L1 difference of the normalized 4-vectors, scaled by (1 + angle between
     * them), so the multiplier is in [1 .. 1+PI].
     *
     * @return one distance per usable reference template (templates that cannot be normalized are skipped);
     *         empty if the unclassified shape itself cannot be normalized
     */
    public List<Distance> computeDistanceMetric()
    {
        List<Distance> distances = new ArrayList<Distance>();

        // normalized variants of the unclassified shape: {as-is, mirrored} x START_POINT_STEPS starting points.
        // Searching the starting point (instead of trusting the major-axis rule alone) keeps the match stable for
        // near-circular fundamentals (circles, squares), whose major axis - and so whose start point - is ill-defined.
        List<double[][]> unknownVariants = new ArrayList<double[][]>();
        for(boolean mirror : new boolean[]{false, true})
        {
            double[][] coefficients = toCoefficientMatrix(unclassifiedShapeDescriptors, mirror);
            for(int step = 0; step < START_POINT_STEPS; step++)
            {
                double[][] variant = normalize(coefficients, step * 2.0 * Math.PI / START_POINT_STEPS);
                if(variant != null)
                    unknownVariants.add(variant);
            }
        }
        if(unknownVariants.isEmpty())
            return(distances);      // degenerate capture (no usable fundamental harmonic)

        for(List<List<Double>> referenceSet : this.referenceDescriptors)
        {
            double[][] reference = normalize(toCoefficientMatrix(referenceSet, false), 0.0d);
            if(reference == null)
                continue;

            double best = Double.POSITIVE_INFINITY;
            for(double[][] unknown : unknownVariants)
                best = Math.min(best, harmonicDistance(unknown, reference));

            if(!Double.isNaN(best) && !Double.isInfinite(best))
                distances.add(new Distance(this.referenceShapeType, best));
        }

        return(distances);
    }

    /**
     * Converts the stored 4-tuples, which are ordered (ax, ay, bx, by), into rows of {a, b, c, d} where
     * x(t) = a*cos + b*sin and y(t) = c*cos + d*sin.
     *
     * @param mirror if true, reflects the shape (y -> -y)
     */
    private static double[][] toCoefficientMatrix(List<List<Double>> harmonics, boolean mirror)
    {
        double[][] m = new double[harmonics.size()][4];
        double sign = mirror ? -1.0 : 1.0;
        for(int k = 0; k < harmonics.size(); k++)
        {
            List<Double> h = harmonics.get(k);
            m[k][0] = h.get(0);         // a = ax
            m[k][1] = h.get(2);         // b = bx
            m[k][2] = sign * h.get(1);  // c = ay
            m[k][3] = sign * h.get(3);  // d = by
        }
        return(m);
    }

    /**
     * Kuhl-Giardina normalization of Fourier coefficients, computed from the coefficients alone:
     *  1. phase-shift every harmonic so the starting point lies on the major axis of the fundamental ellipse;
     *  2. rotate so that major axis lies along x;
     *  3. divide by the semi-major axis length (scale invariance).
     * The DC term (k=0) is dropped.
     *
     * @param h            rows of {a, b, c, d}, index 0 = DC term
     * @param phaseOffset  extra start-point shift (radians of the fundamental) added to the major-axis start point;
     *                     0 gives the standard normalization, PI the other end of the major axis
     * @return normalized rows for harmonics 1..n-1, or null if the fundamental is degenerate
     */
    private static double[][] normalize(double[][] h, double phaseOffset)
    {
        if(h.length <= FUNDAMENTAL)
            return(null);

        double a1 = h[FUNDAMENTAL][0], b1 = h[FUNDAMENTAL][1], c1 = h[FUNDAMENTAL][2], d1 = h[FUNDAMENTAL][3];

        double theta = 0.5 * Math.atan2(2.0 * (a1*b1 + c1*d1), a1*a1 - b1*b1 + c1*c1 - d1*d1) + phaseOffset;

        // fundamental after the phase shift -> orientation and size of its major axis
        double a1s = a1*Math.cos(theta) + b1*Math.sin(theta);
        double c1s = c1*Math.cos(theta) + d1*Math.sin(theta);
        double scale = Math.hypot(a1s, c1s);
        if(scale < EPSILON || Double.isNaN(scale))
            return(null);

        double psi = Math.atan2(c1s, a1s);
        double cosPsi = Math.cos(psi), sinPsi = Math.sin(psi);

        double[][] out = new double[h.length - FUNDAMENTAL][4];
        for(int k = FUNDAMENTAL; k < h.length; k++)
        {
            double cosK = Math.cos(k*theta), sinK = Math.sin(k*theta);
            double a = h[k][0], b = h[k][1], c = h[k][2], d = h[k][3];

            // phase (starting point) shift
            double as =  a*cosK + b*sinK;
            double bs = -a*sinK + b*cosK;
            double cs =  c*cosK + d*sinK;
            double ds = -c*sinK + d*cosK;

            // spatial rotation by -psi, then scale
            double[] row = out[k - FUNDAMENTAL];
            row[0] = ( cosPsi*as + sinPsi*cs) / scale;
            row[1] = ( cosPsi*bs + sinPsi*ds) / scale;
            row[2] = (-sinPsi*as + cosPsi*cs) / scale;
            row[3] = (-sinPsi*bs + cosPsi*ds) / scale;
        }
        return(out);
    }

    /**
     * Sum over harmonics of |u - r|_1 * (1 + angle(u, r)). cos(angle) is clamped to [-1, 1] so rounding can't
     * produce NaN, and the angle term is skipped (multiplier 1) when either vector is ~zero and has no direction.
     */
    private static double harmonicDistance(double[][] u, double[][] r)
    {
        double total = 0.0d;
        int n = Math.min(u.length, r.length);
        for(int k = 0; k < n; k++)
        {
            double dot = 0.0d, uu = 0.0d, rr = 0.0d, l1 = 0.0d;
            for(int i = 0; i < 4; i++)
            {
                dot += u[k][i] * r[k][i];
                uu  += u[k][i] * u[k][i];
                rr  += r[k][i] * r[k][i];
                l1  += Math.abs(u[k][i] - r[k][i]);
            }

            double denominator = Math.sqrt(uu) * Math.sqrt(rr);
            double theta = 0.0d;
            if(denominator > EPSILON)
            {
                double cosTheta = Math.max(-1.0d, Math.min(1.0d, dot / denominator));
                theta = Math.acos(cosTheta);
            }
            total += l1 * (1.0d + theta);
        }
        return(total);
    }

    /**
     * Class encapsulating the computed vector distance measures
     */
    public final class Distance implements Comparable<Distance>
    {
        private Map.Entry<Constants.SHAPE_TYPE,Double> distance;

        public double getDistance()
        {
            return(distance.getValue());
        }

        public Constants.SHAPE_TYPE getShape()
        {
            return(distance.getKey());
        }

        public Distance(Constants.SHAPE_TYPE st, double dist)
        {
            this.distance = new AbstractMap.SimpleEntry<Constants.SHAPE_TYPE,Double>(st,dist);
        }

        public int compareTo(Distance compareDistance)
        {
            // sort in ascending order; Double.compare gives a consistent total order (NaN sorts last)
            return(Double.compare(this.distance.getValue(), compareDistance.getDistance()));
        }

    }

}
