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

import org.mapsforge.core.model.LatLong;

import java.util.Arrays;

/**
 * Collects the nodes of a way while they are decoded and leaves out the ones that are not visible at the requested zoom
 * level, so no objects are created for them.
 */
class WayNodeBuffer {
    private static final int INITIAL_CAPACITY = 256;
    private static final int MIN_NODES_OF_CLOSED_WAY = 4;

    private final double pixelsPerDegree;
    private final double tolerance;

    private double[] latitudes = new double[INITIAL_CAPACITY];
    private double[] longitudes = new double[INITIAL_CAPACITY];
    private int[] keptNodes = new int[INITIAL_CAPACITY];
    private int count;

    /**
     * @param mapSize   the size of the map in pixels at the requested zoom level.
     * @param tolerance the maximum distance in pixels between a way and its left out nodes, 0 keeps all nodes.
     */
    WayNodeBuffer(long mapSize, double tolerance) {
        this.pixelsPerDegree = mapSize / 360d;
        this.tolerance = tolerance;
    }

    void clear() {
        this.count = 0;
    }

    void add(double latitude, double longitude) {
        if (this.count == this.latitudes.length) {
            int capacity = this.count * 2;
            this.latitudes = Arrays.copyOf(this.latitudes, capacity);
            this.longitudes = Arrays.copyOf(this.longitudes, capacity);
            this.keptNodes = new int[capacity];
        }
        this.latitudes[this.count] = latitude;
        this.longitudes[this.count] = longitude;
        ++this.count;
    }

    LatLong[] toLatLongs() {
        if (this.tolerance > 0 && this.count > 2) {
            int keptCount = findVisibleNodes();
            boolean isClosed = this.latitudes[0] == this.latitudes[this.count - 1]
                    && this.longitudes[0] == this.longitudes[this.count - 1];
            if (!isClosed || keptCount >= MIN_NODES_OF_CLOSED_WAY) {
                LatLong[] nodes = new LatLong[keptCount];
                for (int i = 0; i < keptCount; ++i) {
                    nodes[i] = new LatLong(this.latitudes[this.keptNodes[i]], this.longitudes[this.keptNodes[i]]);
                }
                return nodes;
            }
        }

        LatLong[] nodes = new LatLong[this.count];
        for (int i = 0; i < this.count; ++i) {
            nodes[i] = new LatLong(this.latitudes[i], this.longitudes[i]);
        }
        return nodes;
    }

    /**
     * Follows the way in a straight line from the last kept node for as long as the line can pass all nodes in between
     * within the tolerance (sleeve fitting). The first and last node are always kept.
     *
     * @return the number of kept nodes.
     */
    private int findVisibleNodes() {
        double pixelsPerLatitude = this.pixelsPerDegree / Math.cos(Math.toRadians(this.latitudes[0]));
        double toleranceSquared = this.tolerance * this.tolerance;

        this.keptNodes[0] = 0;
        int keptCount = 1;
        int anchor = 0;

        // The directions from the anchor that pass all nodes since the anchor, turning from start to end.
        double startX = 0, startY = 0, endX = 0, endY = 0;
        boolean hasDirections = false;
        double farthest = 0;

        int node = 1;
        while (node < this.count) {
            double x = (this.longitudes[node] - this.longitudes[anchor]) * this.pixelsPerDegree;
            double y = (this.latitudes[node] - this.latitudes[anchor]) * pixelsPerLatitude;
            double distanceSquared = x * x + y * y;

            boolean isPassable;
            if (hasDirections) {
                double distance = Math.sqrt(distanceSquared);
                isPassable = distance >= farthest - this.tolerance
                        && startX * y - startY * x >= 0 && x * endY - y * endX >= 0;
                farthest = Math.max(farthest, distance);
            } else {
                isPassable = true;
            }

            if (!isPassable) {
                anchor = node - 1;
                this.keptNodes[keptCount++] = anchor;
                hasDirections = false;
                farthest = 0;
                continue;
            }

            if (distanceSquared > toleranceSquared) {
                double sin = this.tolerance / Math.sqrt(distanceSquared);
                double cos = Math.sqrt(1 - sin * sin);
                double nodeStartX = x * cos + y * sin;
                double nodeStartY = y * cos - x * sin;
                double nodeEndX = x * cos - y * sin;
                double nodeEndY = y * cos + x * sin;
                if (!hasDirections || startX * nodeStartY - startY * nodeStartX > 0) {
                    startX = nodeStartX;
                    startY = nodeStartY;
                }
                if (!hasDirections || nodeEndX * endY - nodeEndY * endX > 0) {
                    endX = nodeEndX;
                    endY = nodeEndY;
                }
                if (!hasDirections) {
                    farthest = Math.sqrt(distanceSquared);
                    hasDirections = true;
                }
            }
            ++node;
        }

        this.keptNodes[keptCount++] = this.count - 1;
        return keptCount;
    }
}
