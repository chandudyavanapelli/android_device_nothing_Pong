/*
 * SPDX-FileCopyrightText: 2024 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#pragma once

#include <aidl/android/hardware/biometrics/fingerprint/BnFingerprint.h>

#include "LockoutTracker.h"
#include "Session.h"

namespace aidl::android::hardware::biometrics::fingerprint {

class Fingerprint : public BnFingerprint {
  public:
    Fingerprint();
    ~Fingerprint();

    ndk::ScopedAStatus getSensorProps(std::vector<SensorProps>* out) override;
    ndk::ScopedAStatus createSession(int32_t sensorId, int32_t userId,
                                     const std::shared_ptr<ISessionCallback>& cb,
                                     std::shared_ptr<ISession>* out) override;

  private:
    static fingerprint_device_t* openHal();
    static void notify(const fingerprint_msg_t* msg);

    fingerprint_device_t* mDevice;
    std::shared_ptr<Session> mSession;
    LockoutTracker mLockoutTracker;
};

}  // namespace aidl::android::hardware::biometrics::fingerprint
