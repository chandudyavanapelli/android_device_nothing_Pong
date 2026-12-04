/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package vendor.hardware.light;

@VintfStability
interface ILightsExtension {
    oneway void setLightExtensionState(int id, long state, int brightness);
    void setLightFrame(int id, boolean on, in int[] frameColors, int brightness);
}
