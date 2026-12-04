/*
 * SPDX-FileCopyrightText: 2025 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package vendor.noth.hardware.charge;

@VintfStability
interface ICharge {
    int getRemainCapacityInt();
    int getRealCapacityInt();
    int getAbnormalStatusInt();
    int getPlatformVbat();
    int getTypec_cc_orientation();
    String getUsb_real_type();
    int getChgPath();
    int getFgChemical_id();
    int getWls_reverse_status();
    int getWireless_boost_en();
    int getWireless_fw_version();
    void setChargeFccInt(int limit, int step);
    void setUsb_charger_en(int enable);
    void setShip_mode_en(int enable);
    void setAgingTestFlag(int enable);
    void setOnLineParam(int mode, String param);
    int getUsbTemp();
    void setOtgSwitch(int value);
    int getOtgSwitch();
    int getBatQmaxInt();
    int getBatQuseInt();
    int getBatResistanceInt();
    int getMaxChargingCurrentInt();
    int getMaxChargingVoltageInt();
    int GetIbusmAInt();
    int GetVbusUvInt();
    int GetNtChgDataInt(int type);
}
