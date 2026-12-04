/*
 * SPDX-FileCopyrightText: 2025 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
///////////////////////////////////////////////////////////////////////////////
// THIS FILE IS IMMUTABLE. DO NOT EDIT IN ANY CASE.                          //
///////////////////////////////////////////////////////////////////////////////

// This file is a snapshot of an AIDL file. Do not edit it manually. There are
// two cases:
// 1). this is a frozen version file - do not edit this in any case.
// 2). this is a 'current' file. If you make a backwards compatible change to
//     the interface (from the latest frozen version), the build system will
//     prompt you to update this file with `m <name>-update-api`.
//
// You must not make a backward incompatible change to any AIDL file built
// with the aidl_interface module type with versions property set. The module
// type is used to build AIDL files in a way that they can be used across
// independently updatable components of the system. If a device is shipped
// with such a backward incompatible change, it has a high risk of breaking
// later when a module using the interface is updated, e.g., Mainline modules.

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
