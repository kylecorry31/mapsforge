/*
 * Copyright 2015 Ludwig M Brinckmann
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
package org.mapsforge.map.rendertheme;

import org.mapsforge.core.graphics.GraphicFactory;
import org.mapsforge.core.mapelements.MapElementContainer;
import org.mapsforge.core.model.Tile;
import org.mapsforge.map.layer.renderer.CanvasRasterer;
import org.mapsforge.map.layer.renderer.RendererJob;
import org.mapsforge.map.layer.renderer.ShapePaintContainer;
import org.mapsforge.map.rendertheme.rule.RenderTheme;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutionException;

/**
 * A RenderContext contains all the information and data to render a map area, it is passed between
 * calls in order to avoid local data stored in the DatabaseRenderer.
 */
public class RenderContext {

    private static final byte LAYERS = 11;

    private static final double STROKE_INCREASE = 1.5;
    private static final byte STROKE_MIN_ZOOM_LEVEL = 12;
    public final RendererJob rendererJob;
    public final RenderTheme renderTheme;

    // Configuration that drives the rendering
    public final CanvasRasterer canvasRasterer;

    // Data generated for the rendering process
    private int drawingLayer;
    protected final List<MapElementContainer> labels;
    // Indexed by layer, then level. Themes have hundreds of levels and most stay empty, so lists are created on first use.
    protected final List<ShapePaintContainer>[][] ways;


    public RenderContext(RendererJob rendererJob, GraphicFactory graphicFactory) throws InterruptedException, ExecutionException {
        this.rendererJob = rendererJob;
        this.labels = new ArrayList<>();
        this.canvasRasterer = new CanvasRasterer(RenderContext.this, graphicFactory);
        this.renderTheme = rendererJob.renderThemeFuture.get();
        this.renderTheme.scaleTextSize(rendererJob.textScale, rendererJob.tile.zoomLevel);
        this.ways = createWayLists();
        setScaleStrokeWidth(this.rendererJob.tile.zoomLevel);
    }

    public void destroy() {
        this.canvasRasterer.destroy();
    }

    public void setDrawingLayer(byte layer) {
        if (layer < 0) {
            layer = 0;
        } else if (layer >= RenderContext.LAYERS) {
            layer = RenderContext.LAYERS - 1;
        }
        this.drawingLayer = layer;
    }

    public void addToCurrentDrawingLayer(int level, ShapePaintContainer element) {
        addToDrawingLayer(this.drawingLayer, level, element);
    }

    public void addToDrawingLayer(int layer, int level, ShapePaintContainer element) {
        List<ShapePaintContainer>[] levels = this.ways[layer];
        if (levels[level] == null) {
            levels[level] = new ArrayList<>();
        }
        levels[level].add(element);
    }

    public void drawWays() {
        for (List<ShapePaintContainer>[] levels : this.ways) {
            for (List<ShapePaintContainer> wayList : levels) {
                if (wayList == null) {
                    continue;
                }

                for (int index = wayList.size() - 1; index >= 0; --index) {
                    canvasRasterer.drawShapePaintContainer(wayList.get(index));
                }
            }
        }
    }

    public void addLabel(MapElementContainer element) {
        this.labels.add(element);
    }

    public List<MapElementContainer> getLabels() {
        return this.labels;
    }

    public void clearLabels(Set<MapElementContainer> labelsToClear) {
        this.labels.removeAll(labelsToClear);
    }

    /**
     * Just a way of generating a hash key for a tile if only the RendererJob is known.
     *
     * @param tile the tile that changes
     * @return a RendererJob based on the current one, only tile changes
     */
    public RendererJob otherTile(Tile tile) {
        return this.rendererJob.otherTile(tile);
    }

    @SuppressWarnings("unchecked")
    private List<ShapePaintContainer>[][] createWayLists() {
        return (List<ShapePaintContainer>[][]) new List<?>[LAYERS][this.renderTheme.getLevels()];
    }

    /**
     * Sets the scale stroke factor for the given zoom level.
     *
     * @param zoomLevel the zoom level for which the scale stroke factor should be set.
     */
    private void setScaleStrokeWidth(byte zoomLevel) {
        int zoomLevelDiff = Math.max(zoomLevel - STROKE_MIN_ZOOM_LEVEL, 0);
        this.renderTheme.scaleStrokeWidth((float) Math.pow(STROKE_INCREASE, zoomLevelDiff), this.rendererJob.tile.zoomLevel);
    }
}
