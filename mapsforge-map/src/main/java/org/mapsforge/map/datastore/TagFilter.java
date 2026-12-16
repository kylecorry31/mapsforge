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
package org.mapsforge.map.datastore;

import org.mapsforge.core.model.Tag;

/**
 * Selects ways by their tags while a map is read, so the rest of the data of other ways can be skipped.
 */
public interface TagFilter {

    /**
     * @param tag a tag of a way. The name, reference and house number of the way are not passed in.
     *            Numeric values may be passed in as the placeholder the map file stores for them, such as %f.
     * @return true if a way with this tag should be read.
     */
    boolean accepts(Tag tag);
}
