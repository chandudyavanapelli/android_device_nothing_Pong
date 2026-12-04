/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph;

interface IGlyphController {
    void setFrame(in int[] colors, @nullable String device);
    void clearFrame();
}
