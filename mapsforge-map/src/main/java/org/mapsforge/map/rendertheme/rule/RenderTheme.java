/*
 * Copyright 2010, 2011, 2012, 2013 mapsforge.org
 * Copyright 2015 Ludwig M Brinckmann
 * Copyright 2016 devemux86
 * Copyright 2017 usrusr
 * Copyright 2024 Sublimis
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
package org.mapsforge.map.rendertheme.rule;

import org.mapsforge.core.model.Tag;
import org.mapsforge.core.util.Utils;
import org.mapsforge.map.datastore.PointOfInterest;
import org.mapsforge.map.layer.hills.HillsRenderConfig;
import org.mapsforge.map.layer.renderer.PolylineContainer;
import org.mapsforge.map.model.DisplayModel;
import org.mapsforge.map.rendertheme.RenderCallback;
import org.mapsforge.map.rendertheme.RenderContext;
import org.mapsforge.map.rendertheme.renderinstruction.Hillshading;
import org.mapsforge.map.rendertheme.renderinstruction.RenderInstruction;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A RenderTheme defines how ways and nodes are drawn.
 */
public class RenderTheme {

    private static final int MATCHING_CACHE_SIZE = 8192;

    private final float baseStrokeWidth;
    private final float baseTextSize;
    private final boolean hasBackgroundOutside;
    private volatile int levels;
    private final int mapBackground;
    private final int mapBackgroundOutside;
    private final Map<Integer, RenderInstruction[]> wayMatchingCache;
    private final Map<Integer, RenderInstruction[]> poiMatchingCache;

    // Note: rulesList and hillShadings are not synchronized because it seems they are not being updated once the theme is loaded.
    private final ArrayList<Rule> rulesList; // NOPMD we need specific interface
    private int[] ruleKeyCodes;
    private final ArrayList<Hillshading> hillShadings = new ArrayList<>(); // NOPMD specific interface for trimToSize

    private final Map<Byte, Float> strokeScales = new HashMap<>();
    private final Map<Byte, Float> textScales = new HashMap<>();

    RenderTheme(RenderThemeBuilder renderThemeBuilder) {
        this.baseStrokeWidth = renderThemeBuilder.baseStrokeWidth;
        this.baseTextSize = renderThemeBuilder.baseTextSize;
        this.hasBackgroundOutside = renderThemeBuilder.hasBackgroundOutside;
        this.mapBackground = renderThemeBuilder.mapBackground;
        this.mapBackgroundOutside = renderThemeBuilder.mapBackgroundOutside;
        this.rulesList = new ArrayList<>();
        this.poiMatchingCache = new ConcurrentHashMap<>();
        this.wayMatchingCache = new ConcurrentHashMap<>();
    }

    /**
     * Must be called when this RenderTheme gets destroyed to clean up and free resources.
     */
    public void destroy() {
        this.poiMatchingCache.clear();

        this.wayMatchingCache.clear();

        for (Rule r : this.rulesList) {
            r.destroy();
        }
    }

    /**
     * @return the number of distinct drawing levels required by this RenderTheme.
     */
    public int getLevels() {
        return this.levels;
    }

    void setLevels(int levels) {
        this.levels = levels;
    }

    /**
     * @return the map background color of this RenderTheme.
     */
    public int getMapBackground() {
        return this.mapBackground;
    }

    /**
     * @return the background color that applies to areas outside the map.
     */
    public int getMapBackgroundOutside() {
        return this.mapBackgroundOutside;
    }

    /**
     * @return true if map color is defined for outside areas.
     */
    public boolean hasMapBackgroundOutside() {
        return this.hasBackgroundOutside;
    }

    /**
     * Matches a closed way with the given parameters against this RenderTheme.
     *
     * @param renderCallback the callback implementation which will be executed on each match.
     * @param renderContext
     * @param way
     */
    public void matchClosedWay(RenderCallback renderCallback, final RenderContext renderContext, PolylineContainer way) {
        matchWay(renderCallback, renderContext, Closed.YES, way);
    }

    /**
     * Matches a linear way with the given parameters against this RenderTheme.
     *
     * @param renderCallback the callback implementation which will be executed on each match.
     * @param renderContext
     * @param way
     */
    public void matchLinearWay(RenderCallback renderCallback, final RenderContext renderContext, PolylineContainer way) {
        matchWay(renderCallback, renderContext, Closed.NO, way);
    }

    /**
     * Matches a node with the given parameters against this RenderTheme.
     *
     * @param renderCallback the callback implementation which will be executed on each match.
     * @param renderContext
     * @param poi            the point of interest.
     */
    public void matchNode(RenderCallback renderCallback, final RenderContext renderContext, PointOfInterest poi) {
        // check cached instructions
        int matchingCacheKey = computeMatchingCacheKey(poi.tags, renderContext.rendererJob.tile.zoomLevel, Closed.NO);

        final RenderInstruction[] instructions = this.poiMatchingCache.get(matchingCacheKey);
        if (instructions != null) {
            //noinspection ForLoopReplaceableByForEach
            for (int i = 0; i < instructions.length; ++i) {
                instructions[i].renderNode(renderCallback, renderContext, poi);
            }
            return;
        }

        // cache miss
        List<RenderInstruction> matchingList = new ArrayList<>();
        for (int i = 0, n = rulesList.size(); i < n; i++) {
            rulesList.get(i).matchNode(renderCallback, renderContext, matchingList, poi);
        }
        RenderInstruction[] matchingListA = new RenderInstruction[matchingList.size()];
        matchingList.toArray(matchingListA);

        if (this.poiMatchingCache.size() >= MATCHING_CACHE_SIZE) {
            this.poiMatchingCache.clear();
        }
        this.poiMatchingCache.put(matchingCacheKey, matchingListA);
    }

    /**
     * Scales the stroke width of this RenderTheme by the given factor for a given zoom level
     *
     * @param scaleFactor the factor by which the stroke width should be scaled.
     * @param zoomLevel   the zoom level to which this is applied.
     */
    public void scaleStrokeWidth(float scaleFactor, byte zoomLevel) {
        synchronized (this.strokeScales) {
            if (!strokeScales.containsKey(zoomLevel) || scaleFactor != strokeScales.get(zoomLevel)) {
                for (int i = 0, n = this.rulesList.size(); i < n; ++i) {
                    Rule rule = this.rulesList.get(i);
                    if (rule.zoomMin <= zoomLevel && rule.zoomMax >= zoomLevel) {
                        rule.scaleStrokeWidth(scaleFactor * this.baseStrokeWidth * DisplayModel.lineScale, zoomLevel);
                    }
                }
                strokeScales.put(zoomLevel, scaleFactor);
            }
        }
    }

    /**
     * Scales the text size of this RenderTheme by the given factor for a given zoom level.
     *
     * @param scaleFactor the factor by which the text size should be scaled.
     * @param zoomLevel   the zoom level to which this is applied.
     */
    public void scaleTextSize(float scaleFactor, byte zoomLevel) {
        synchronized (this.textScales) {
            if (!textScales.containsKey(zoomLevel) || scaleFactor != textScales.get(zoomLevel)) {
                for (int i = 0, n = this.rulesList.size(); i < n; ++i) {
                    Rule rule = this.rulesList.get(i);
                    if (rule.zoomMin <= zoomLevel && rule.zoomMax >= zoomLevel) {
                        rule.scaleTextSize(scaleFactor * this.baseTextSize * DisplayModel.textScale, zoomLevel);
                    }
                }
                textScales.put(zoomLevel, scaleFactor);
            }
        }
    }

    void addRule(Rule rule) {
        this.rulesList.add(rule);
    }

    void addHillShadings(Hillshading hillshading) {
        this.hillShadings.add(hillshading);
    }

    void complete() {
        this.rulesList.trimToSize();
        this.hillShadings.trimToSize();
        for (int i = 0, n = this.rulesList.size(); i < n; ++i) {
            this.rulesList.get(i).onComplete();
        }
        this.ruleKeyCodes = findRuleKeyCodes();
    }

    /**
     * @param shapes whether instructions that draw shapes count.
     * @param labels whether instructions that add labels or symbols count.
     * @return true if this RenderTheme has an instruction for ways with the given tags.
     */
    public boolean hasWayInstruction(List<Tag> tags, byte zoomLevel, boolean shapes, boolean labels) {
        return hasInstruction(getWayInstructions(tags, zoomLevel, Closed.NO), shapes, labels)
                || hasInstruction(getWayInstructions(tags, zoomLevel, Closed.YES), shapes, labels);
    }

    private static boolean hasInstruction(RenderInstruction[] instructions, boolean shapes, boolean labels) {
        for (RenderInstruction instruction : instructions) {
            if (instruction.isLabel() ? labels : shapes) {
                return true;
            }
        }
        return false;
    }

    private void matchWay(RenderCallback renderCallback, final RenderContext renderContext, Closed closed, PolylineContainer way) {
        for (RenderInstruction instruction : getWayInstructions(way.getTags(), way.getUpperLeft().zoomLevel, closed)) {
            instruction.renderWay(renderCallback, renderContext, way);
        }
    }

    private RenderInstruction[] getWayInstructions(List<Tag> tags, byte zoomLevel, Closed closed) {
        int matchingCacheKey = computeMatchingCacheKey(tags, zoomLevel, closed);
        RenderInstruction[] instructions = this.wayMatchingCache.get(matchingCacheKey);
        if (instructions == null) {
            List<RenderInstruction> matchingList = new ArrayList<>();
            for (int i = 0, n = rulesList.size(); i < n; i++) {
                rulesList.get(i).matchWay(tags, zoomLevel, closed, matchingList);
            }
            instructions = matchingList.toArray(new RenderInstruction[0]);
            if (this.wayMatchingCache.size() >= MATCHING_CACHE_SIZE) {
                this.wayMatchingCache.clear();
            }
            this.wayMatchingCache.put(matchingCacheKey, instructions);
        }
        return instructions;
    }

    public void traverseRules(Rule.RuleVisitor visitor) {
        for (Rule rule : this.rulesList) {
            rule.apply(visitor);
        }
    }

    public void matchHillShadings(RenderContext renderContext, HillsRenderConfig hillsRenderConfig) {
        for (Hillshading hillShading : hillShadings)
            hillShading.render(renderContext, hillsRenderConfig);
    }

    private static final int keyCodeName = Utils.hashTagParameter("name");

    /**
     * Compute key for matching cached set of instructions. Tags that no rule depends on are left out, so ways and nodes
     * that only differ in them share their instructions.
     */
    private Integer computeMatchingCacheKey(List<Tag> tags, byte zoomLevel, Closed closed) {
        int result = 1;
        result = 31 * result + ((closed == null) ? 0 : closed.hashCode());
        if (tags != null) {
            // Rules for any tag don't match elements without tags.
            result = 31 * result + (tags.isEmpty() ? 0 : 1);
            for (int i = 0, n = tags.size(); i < n; i++) {
                Tag tag = tags.get(i);
                if (this.ruleKeyCodes == null || Arrays.binarySearch(this.ruleKeyCodes, tag.keyCode) >= 0) {
                    // Names are mostly unique, so only their presence is used.
                    result = 31 * result + (keyCodeName == tag.keyCode ? keyCodeName : tag.hashCode());
                }
            }
        }
        result = 31 * result + zoomLevel;
        return result;
    }

    /**
     * @return the sorted codes of the tag keys that the rules depend on, or null if they depend on all keys.
     */
    private int[] findRuleKeyCodes() {
        Set<Integer> keyCodes = new TreeSet<>();
        for (Rule rule : this.rulesList) {
            if (!rule.collectKeys(keyCodes)) {
                return null;
            }
        }
        int[] sortedKeyCodes = new int[keyCodes.size()];
        int index = 0;
        for (int keyCode : keyCodes) {
            sortedKeyCodes[index++] = keyCode;
        }
        return sortedKeyCodes;
    }
}
