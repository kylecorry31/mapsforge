/*
 * Copyright 2010, 2011, 2012, 2013 mapsforge.org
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
import org.mapsforge.core.model.Tag;
import org.mapsforge.core.model.Tile;
import org.mapsforge.core.util.MercatorProjection;
import org.mapsforge.map.datastore.MapReadResult;
import org.mapsforge.map.datastore.PointOfInterest;
import org.mapsforge.map.datastore.Way;
import org.mapsforge.map.reader.header.MapFileInfo;

import java.io.File;
import java.util.ArrayList;

public class MapFileWithDataTest {
    private static final File MAP_FILE = new File("src/test/resources/with_data/output.map");
    private static final byte ZOOM_LEVEL_MAX = 11;
    private static final int ZOOM_LEVEL_MIN = 6;

    private static void assertLatLongsEquals(LatLong[][] latLongs1, LatLong[][] latLongs2) {
        Assert.assertEquals(latLongs1.length, latLongs2.length);

        for (int i = 0; i < latLongs1.length; ++i) {
            Assert.assertEquals(latLongs1[i].length, latLongs2[i].length);

            for (int j = 0; j < latLongs1[i].length; ++j) {
                LatLong latLong1 = latLongs1[i][j];
                LatLong latLong2 = latLongs2[i][j];

                Assert.assertEquals(latLong1.latitude, latLong2.latitude, 0.000001);
                Assert.assertEquals(latLong1.longitude, latLong2.longitude, 0.000001);
            }
        }
    }

    private static void checkPointOfInterest(PointOfInterest pointOfInterest) {
        Assert.assertEquals(7, pointOfInterest.layer);
        Assert.assertEquals(0.04, pointOfInterest.position.latitude, 0.000001);
        Assert.assertEquals(0.08, pointOfInterest.position.longitude, 0);
        Assert.assertEquals(4, pointOfInterest.tags.size());
        Assert.assertTrue(pointOfInterest.tags.contains(new Tag("place=country")));
        Assert.assertTrue(pointOfInterest.tags.contains(new Tag("name=АБВГДЕЖЗ")));
        Assert.assertTrue(pointOfInterest.tags.contains(new Tag("addr:housenumber=абвгдежз")));
        Assert.assertTrue(pointOfInterest.tags.contains(new Tag("ele=25")));
    }

    private static void checkWay(Way way) {
        Assert.assertEquals(4, way.layer);
        Assert.assertNull(way.labelPosition);

        LatLong latLong1 = new LatLong(0.00, 0.00);
        LatLong latLong2 = new LatLong(0.04, 0.08);
        LatLong latLong3 = new LatLong(0.08, 0.00);
        LatLong[][] latLongsExpected = new LatLong[][]{{latLong1, latLong2, latLong3}};

        assertLatLongsEquals(latLongsExpected, way.latLongs);
        Assert.assertEquals(3, way.tags.size());
        Assert.assertTrue(way.tags.contains(new Tag("highway=motorway")));
        Assert.assertTrue(way.tags.contains(new Tag("name=ÄÖÜ")));
        Assert.assertTrue(way.tags.contains(new Tag("ref=äöü")));
    }

    @Test
    public void executeQueryTest() {
        MapFile mapFile = new MapFile(MAP_FILE);

        MapFileInfo mapFileInfo = mapFile.getMapFileInfo();
        Assert.assertTrue(mapFileInfo.debugFile);

        for (byte zoomLevel = ZOOM_LEVEL_MIN; zoomLevel <= ZOOM_LEVEL_MAX; ++zoomLevel) {
            int tileX = MercatorProjection.longitudeToTileX(0.04, zoomLevel);
            int tileY = MercatorProjection.latitudeToTileY(0.04, zoomLevel);
            Tile tile = new Tile(tileX, tileY, zoomLevel, 256);

            MapReadResult mapReadResult = mapFile.readMapData(tile);

            Assert.assertEquals(1, mapReadResult.pois.size());
            Assert.assertEquals(1, mapReadResult.ways.size());

            checkPointOfInterest(new ArrayList<>(mapReadResult.pois).get(0));
            checkWay(new ArrayList<>(mapReadResult.ways).get(0));
        }

        mapFile.close();
    }

    @Test
    public void readsOnlyWaysAcceptedByWayFilter() {
        MapFile mapFile = new MapFile(MAP_FILE);
        Tile tile = getTile();

        MapReadResult accepted = mapFile.readMapData(tile, tile, tags -> tags.contains(new Tag("ref=äöü")));
        MapReadResult rejected = mapFile.readMapData(tile, tile, tags -> false);

        Assert.assertEquals(1, accepted.pois.size());
        Assert.assertEquals(1, accepted.ways.size());
        checkWay(accepted.ways.get(0));
        Assert.assertEquals(1, rejected.pois.size());
        Assert.assertTrue(rejected.ways.isEmpty());

        mapFile.close();
    }

    @Test
    public void readsOnlyNamedWaysAcceptedByTagFilter() {
        MapFile mapFile = new MapFile(MAP_FILE);
        Tile tile = getTile();

        MapReadResult accepted = mapFile.readNamedWays(tile, tile, tag -> tag.equals(new Tag("highway=motorway")));
        MapReadResult rejected = mapFile.readNamedWays(tile, tile, tag -> tag.key.equals("waterway"));

        Assert.assertTrue(accepted.pois.isEmpty());
        Assert.assertEquals(1, accepted.ways.size());
        checkWay(accepted.ways.get(0));
        Assert.assertTrue(rejected.ways.isEmpty());

        mapFile.close();
    }

    private static Tile getTile() {
        int tileX = MercatorProjection.longitudeToTileX(0.04, ZOOM_LEVEL_MAX);
        int tileY = MercatorProjection.latitudeToTileY(0.04, ZOOM_LEVEL_MAX);
        return new Tile(tileX, tileY, ZOOM_LEVEL_MAX, 256);
    }

    @Test
    public void wayNodeToleranceOnlyAppliesToItsOwnMapFile() {
        MapFile simplified = new MapFile(MAP_FILE);
        MapFile complete = new MapFile(MAP_FILE);
        simplified.wayNodeTolerance = 1000;

        Assert.assertEquals(2, countWayNodes(simplified));
        Assert.assertEquals(3, countWayNodes(complete));

        simplified.close();
        complete.close();
    }

    private static int countWayNodes(MapFile mapFile) {
        byte zoomLevel = ZOOM_LEVEL_MIN;
        int tileX = MercatorProjection.longitudeToTileX(0.04, zoomLevel);
        int tileY = MercatorProjection.latitudeToTileY(0.04, zoomLevel);
        MapReadResult mapReadResult = mapFile.readMapData(new Tile(tileX, tileY, zoomLevel, 256));
        return new ArrayList<>(mapReadResult.ways).get(0).latLongs[0].length;
    }
}
