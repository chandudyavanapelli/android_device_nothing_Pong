/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package vendor.noth.hardware.sensor.sensor_extension;

@VintfStability
interface ISensorExtension {
    int[] execSyncIntInt(int sensor, int cmd, int arg, in int[] data);
    float[] execSyncIntFloat(int sensor, int cmd, int arg, in int[] data);
}
