/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#define LOG_TAG "android.hardware.biometrics.fingerprint-service.nt.pong"

#include "UdfpsHandler.h"

#include <android-base/file.h>
#include <android-base/logging.h>
#include <android-base/unique_fd.h>
#include <fcntl.h>
#include <poll.h>
#include <unistd.h>

#include <chrono>

using namespace std::chrono_literals;

namespace aidl::android::hardware::biometrics::fingerprint {

namespace {

constexpr char kFodHbmPath[] =
        "/sys/devices/platform/soc/soc:qcom,dsi-display-primary/force_fod_ui";
constexpr char kFodUiPath[] = "/sys/devices/platform/soc/soc:qcom,dsi-display-primary/fod_ui";

void setFodHbm(bool enabled) {
    if (!::android::base::WriteStringToFile(enabled ? "1" : "0", kFodHbmPath)) {
        PLOG(ERROR) << "Failed to write " << kFodHbmPath;
    }
}

// From screen off, the panel lights the sensor only after it has powered on.
void waitForFodUi() {
    ::android::base::unique_fd fd(open(kFodUiPath, O_RDONLY));
    if (fd < 0) {
        PLOG(ERROR) << "Failed to open " << kFodUiPath;
        return;
    }

    auto deadline = std::chrono::steady_clock::now() + 500ms;
    struct pollfd fodUiPoll = {.fd = fd.get(), .events = POLLERR | POLLPRI};
    char status;
    while (pread(fd.get(), &status, sizeof(status), 0) == sizeof(status) && status == '0') {
        auto timeout = std::chrono::duration_cast<std::chrono::milliseconds>(
                deadline - std::chrono::steady_clock::now());
        if (timeout <= 0ms) {
            LOG(WARNING) << "Timed out waiting for FOD UI";
            return;
        }
        int ret = poll(&fodUiPoll, 1, timeout.count());
        if (ret < 0) {
            PLOG(ERROR) << "Failed to poll " << kFodUiPath;
            return;
        }
        if (ret == 0) {
            LOG(WARNING) << "Timed out waiting for FOD UI";
            return;
        }
    }
}

}  // anonymous namespace

void UdfpsHandler::init(fingerprint_device_t* device) {
    mDevice = device;
    setFodHbm(false);
}

void UdfpsHandler::onFingerDown() {
    {
        std::lock_guard<std::mutex> lock(mMutex);
        mFingerDown = true;
        setFodHbm(true);
    }

    waitForFodUi();

    std::lock_guard<std::mutex> lock(mMutex);
    if (mFingerDown) mDevice->goodixExtCmd(mDevice, 1, 0);
}

void UdfpsHandler::onFingerUp() {
    std::lock_guard<std::mutex> lock(mMutex);
    mFingerDown = false;
    setFodHbm(false);
    mDevice->goodixExtCmd(mDevice, 0, 0);
}

}  // namespace aidl::android::hardware::biometrics::fingerprint
