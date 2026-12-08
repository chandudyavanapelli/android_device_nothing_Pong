/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#define LOG_TAG "vendor.lineage.touch-service.nt.pong"

#include "EdgeRejection.h"

#include <android-base/file.h>
#include <android-base/logging.h>

using ::android::base::WriteStringToFile;

namespace {

constexpr const char* kEdgeModePath = "/sys/devices/platform/goodix_ts.0/edge_mode";

// Surface.ROTATION_90 and ROTATION_270
constexpr int32_t kRotation90 = 1;
constexpr int32_t kRotation270 = 3;

constexpr const char* kEdgeModePortrait = "0";
constexpr const char* kEdgeModeUsbLeft = "2";
constexpr const char* kEdgeModeUsbRight = "3";

}  // anonymous namespace

namespace aidl {
namespace vendor {
namespace nothing {
namespace hardware {
namespace touch {

ndk::ScopedAStatus EdgeRejection::setRotation(int32_t rotation) {
    const char* mode = rotation == kRotation90    ? kEdgeModeUsbRight
                       : rotation == kRotation270 ? kEdgeModeUsbLeft
                                                  : kEdgeModePortrait;
    if (!WriteStringToFile(mode, kEdgeModePath, true)) {
        LOG(ERROR) << "Failed to write EdgeRejection mode";
        return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
    }

    return ndk::ScopedAStatus::ok();
}

}  // namespace touch
}  // namespace hardware
}  // namespace nothing
}  // namespace vendor
}  // namespace aidl
