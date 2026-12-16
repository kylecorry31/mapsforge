/*
 * Copyright 2026 Kyle Corry
 *
 * This program is free software: you can redistribute it and/or modify it under the
 * terms of the GNU Lesser General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY
 * WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A
 * PARTICULAR PURPOSE. See the GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License along with
 * this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.mapsforge.map.reader;

import org.junit.Assert;
import org.junit.Test;
import org.mapsforge.core.model.LatLong;

import java.util.Random;

public class WayNodeBufferTest {
    private static final long MAP_SIZE = 256L << 14;
    private static final double TOLERANCE = 0.3;
    private static final double PIXEL = 360d / MAP_SIZE;

    @Test
    public void keepsAllNodesWithoutTolerance() {
        LatLong[] nodes = simplify(0, new double[][]{{0, 0}, {1, 0}, {2, 0}});
        Assert.assertEquals(3, nodes.length);
    }

    @Test
    public void leavesOutNodesOfStraightLine() {
        LatLong[] nodes = simplify(TOLERANCE, new double[][]{{0, 0}, {1, 0.1}, {2, -0.1}, {3, 0}});
        Assert.assertArrayEquals(new LatLong[]{node(0, 0), node(3, 0)}, nodes);
    }

    @Test
    public void keepsCorners() {
        LatLong[] nodes = simplify(TOLERANCE, new double[][]{{0, 0}, {5, 0}, {10, 0}, {10, 5}, {10, 10}});
        Assert.assertArrayEquals(new LatLong[]{node(0, 0), node(10, 0), node(10, 10)}, nodes);
    }

    @Test
    public void keepsTurningPointOfLineThatGoesBack() {
        LatLong[] nodes = simplify(TOLERANCE, new double[][]{{0, 0}, {10, 0}, {5, 0}});
        Assert.assertArrayEquals(new LatLong[]{node(0, 0), node(10, 0), node(5, 0)}, nodes);
    }

    @Test
    public void keepsSmallClosedWays() {
        LatLong[] nodes = simplify(TOLERANCE, new double[][]{{0, 0}, {0.1, 0}, {0.1, 0.1}, {0, 0}});
        Assert.assertEquals(4, nodes.length);
    }

    @Test
    public void staysWithinTolerance() {
        Random random = new Random(1);
        for (int way = 0; way < 200; ++way) {
            double[][] points = new double[1000][];
            double x = 0, y = 0, direction = 0;
            for (int i = 0; i < points.length; ++i) {
                points[i] = new double[]{x, y};
                direction += random.nextGaussian() * 0.5;
                x += Math.cos(direction) * 0.4;
                y += Math.sin(direction) * 0.4;
            }
            LatLong[] nodes = simplify(TOLERANCE, points);

            Assert.assertTrue(nodes.length < points.length / 2);
            for (double[] point : points) {
                Assert.assertTrue(distance(node(point[0], point[1]), nodes) <= TOLERANCE * 1.01);
            }
        }
    }

    private static LatLong node(double x, double y) {
        return new LatLong(y * PIXEL, x * PIXEL);
    }

    private static LatLong[] simplify(double tolerance, double[][] points) {
        WayNodeBuffer buffer = new WayNodeBuffer(MAP_SIZE, tolerance);
        for (double[] point : points) {
            LatLong node = node(point[0], point[1]);
            buffer.add(node.latitude, node.longitude);
        }
        return buffer.toLatLongs();
    }

    private static double distance(LatLong node, LatLong[] way) {
        double minimum = Double.MAX_VALUE;
        for (int i = 1; i < way.length; ++i) {
            double dx = way[i].longitude - way[i - 1].longitude;
            double dy = way[i].latitude - way[i - 1].latitude;
            double px = node.longitude - way[i - 1].longitude;
            double py = node.latitude - way[i - 1].latitude;
            double lengthSquared = dx * dx + dy * dy;
            double position = lengthSquared == 0 ? 0 : Math.max(0, Math.min(1, (px * dx + py * dy) / lengthSquared));
            minimum = Math.min(minimum, Math.hypot(px - position * dx, py - position * dy));
        }
        return minimum / PIXEL;
    }
}
