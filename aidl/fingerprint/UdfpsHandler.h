/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#pragma once

#include <mutex>

#include "fingerprint.h"

namespace aidl::android::hardware::biometrics::fingerprint {

class UdfpsHandler {
  public:
    void init(fingerprint_device_t* device);
    void onFingerDown();
    void onFingerUp();

  private:
    fingerprint_device_t* mDevice = nullptr;
    std::mutex mMutex;
    bool mFingerDown = false;
};

}  // namespace aidl::android::hardware::biometrics::fingerprint
