/*
 * SPDX-FileCopyrightText: 2022 The Android Open Source Project
 * SPDX-FileCopyrightText: 2024 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#pragma once

#include <cstdint>

namespace aidl::android::hardware::biometrics::fingerprint {

class LockoutTracker {
  public:
    enum class LockoutMode : int8_t { kNone = 0, kTimed, kPermanent };

    void reset(bool clearAttemptCounter);
    LockoutMode getMode();
    void addFailedAttempt();
    int64_t getLockoutTimeLeft();

  private:
    int32_t mFailedCount = 0;
    int64_t mLockoutTimedStart = 0;
    LockoutMode mCurrentMode = LockoutMode::kNone;
};

}  // namespace aidl::android::hardware::biometrics::fingerprint
