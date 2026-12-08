/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package vendor.nothing.hardware.touch;

@VintfStability
interface IEdgeRejection {
    /**
     * Rejects touches along the screen edges held in the given Surface.ROTATION_* rotation.
     */
    void setRotation(int rotation);
}
