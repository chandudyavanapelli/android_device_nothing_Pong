/*
 * SPDX-FileCopyrightText: 2022 The Android Open Source Project
 * SPDX-FileCopyrightText: 2024 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#include "LockoutTracker.h"

#include <util/Util.h>

namespace aidl::android::hardware::biometrics::fingerprint {

namespace {
constexpr int32_t kLockoutTimedThreshold = 5;
constexpr int64_t kLockoutTimedDurationMs = 10000;
constexpr int32_t kLockoutPermanentThreshold = 20;
}  // namespace

void LockoutTracker::reset(bool clearAttemptCounter) {
    if (clearAttemptCounter) {
        mFailedCount = 0;
    }
    mLockoutTimedStart = 0;
    mCurrentMode = LockoutMode::kNone;
}

void LockoutTracker::addFailedAttempt() {
    mFailedCount++;
    if (mFailedCount >= kLockoutPermanentThreshold) {
        mCurrentMode = LockoutMode::kPermanent;
    } else if (mFailedCount >= kLockoutTimedThreshold && mCurrentMode == LockoutMode::kNone) {
        mCurrentMode = LockoutMode::kTimed;
        mLockoutTimedStart = Util::getSystemNanoTime();
    }
}

LockoutTracker::LockoutMode LockoutTracker::getMode() {
    if (mCurrentMode == LockoutMode::kTimed &&
        Util::hasElapsed(mLockoutTimedStart, kLockoutTimedDurationMs)) {
        mCurrentMode = LockoutMode::kNone;
        mLockoutTimedStart = 0;
    }

    return mCurrentMode;
}

int64_t LockoutTracker::getLockoutTimeLeft() {
    if (mLockoutTimedStart <= 0) {
        return 0;
    }

    int64_t elapsedMs = (Util::getSystemNanoTime() - mLockoutTimedStart) / 1000000LL;
    return kLockoutTimedDurationMs - elapsedMs;
}

}  // namespace aidl::android::hardware::biometrics::fingerprint
