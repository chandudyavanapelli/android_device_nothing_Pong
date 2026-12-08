/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#pragma once

#include <aidl/vendor/nothing/hardware/touch/BnEdgeRejection.h>

namespace aidl {
namespace vendor {
namespace nothing {
namespace hardware {
namespace touch {

class EdgeRejection : public BnEdgeRejection {
  public:
    ndk::ScopedAStatus setRotation(int32_t rotation) override;
};

}  // namespace touch
}  // namespace hardware
}  // namespace nothing
}  // namespace vendor
}  // namespace aidl
