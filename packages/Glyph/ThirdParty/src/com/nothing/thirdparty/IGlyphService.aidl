/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.nothing.thirdparty;

interface IGlyphService {
    void setFrameColors(in int[] colors);
    void openSession();
    void closeSession();
    boolean register(String targetDevice);
    boolean registerSDK(String key, String targetDevice);
    boolean registerMatrixSDK(String key);
    void setMatrixColors(in int[] colors);
    void setGlyphMatrixTimeout(boolean enable);
    void setAppMatrixColors(in int[] colors);
    void closeAppMatrix();
}
