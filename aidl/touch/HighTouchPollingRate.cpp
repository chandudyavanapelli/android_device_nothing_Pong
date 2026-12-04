/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#define LOG_TAG "vendor.lineage.touch-service.nt.pong"

#include "HighTouchPollingRate.h"

#include <android-base/file.h>
#include <android-base/logging.h>

using ::android::base::WriteStringToFile;

namespace {

constexpr const char* kGameModePath = "/sys/devices/platform/goodix_ts.0/game_mode";

}  // anonymous namespace

namespace aidl {
namespace vendor {
namespace lineage {
namespace touch {

// The node is write only, so keep track of the last state set.
ndk::ScopedAStatus HighTouchPollingRate::getEnabled(bool* _aidl_return) {
    *_aidl_return = mEnabled;
    return ndk::ScopedAStatus::ok();
}

ndk::ScopedAStatus HighTouchPollingRate::setEnabled(bool enabled) {
    if (!WriteStringToFile(enabled ? "1" : "0", kGameModePath)) {
        LOG(ERROR) << "Failed to write " << kGameModePath;
        return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
    }

    mEnabled = enabled;
    return ndk::ScopedAStatus::ok();
}

}  // namespace touch
}  // namespace lineage
}  // namespace vendor
}  // namespace aidl
