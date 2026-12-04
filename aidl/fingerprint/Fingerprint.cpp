/*
 * SPDX-FileCopyrightText: 2024 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#define LOG_TAG "android.hardware.biometrics.fingerprint-service.nt.pong"

#include "Fingerprint.h"

#include <android-base/logging.h>
#include <android-base/parseint.h>
#include <android-base/strings.h>
#include <fingerprint.sysprop.h>
#include <log/log.h>

namespace aidl::android::hardware::biometrics::fingerprint {

namespace {
using ::android::base::ParseInt;
using ::android::base::Split;
namespace FingerprintHalProperties = ::android::fingerprint::lineage::FingerprintHalProperties;

constexpr int32_t kMaxEnrollmentsPerUser = 5;
constexpr uint16_t kVersion = HARDWARE_MODULE_API_VERSION(2, 1);

Fingerprint* sInstance;

FingerprintSensorType getSensorType() {
    auto type = FingerprintHalProperties::type().value_or("");
    if (type.empty() || type == "rear") return FingerprintSensorType::REAR;
    if (type == "udfps") return FingerprintSensorType::UNDER_DISPLAY_OPTICAL;
    if (type == "udfps-us") return FingerprintSensorType::UNDER_DISPLAY_ULTRASONIC;
    if (type == "side") return FingerprintSensorType::POWER_BUTTON;
    if (type == "home") return FingerprintSensorType::HOME_BUTTON;
    ALOGE("Unknown sensor type: %s", type.c_str());
    return FingerprintSensorType::UNKNOWN;
}

std::vector<SensorLocation> getSensorLocations() {
    std::vector<SensorLocation> locations;
    auto prop = FingerprintHalProperties::sensor_location().value_or("");
    if (prop.empty()) return locations;
    for (const auto& entry : Split(prop, ",")) {
        auto dim = Split(entry, "|");
        SensorLocation location;
        if ((dim.size() != 3 && dim.size() != 4) || !ParseInt(dim[0], &location.sensorLocationX) ||
            !ParseInt(dim[1], &location.sensorLocationY) ||
            !ParseInt(dim[2], &location.sensorRadius)) {
            ALOGE("Invalid sensor location: %s", entry.c_str());
            continue;
        }
        if (dim.size() == 4) location.display = dim[3];
        locations.push_back(location);
    }
    return locations;
}
}  // namespace

Fingerprint::Fingerprint() {
    sInstance = this;
    mDevice = openHal();
}

Fingerprint::~Fingerprint() {
    if (mDevice) {
        mDevice->common.close(reinterpret_cast<hw_device_t*>(mDevice));
    }
}

fingerprint_device_t* Fingerprint::openHal() {
    const hw_module_t* module = nullptr;
    int err = hw_get_module(FINGERPRINT_HARDWARE_MODULE_ID, &module);
    if (err) {
        ALOGE("Can't open fingerprint HW module, error: %d", err);
        return nullptr;
    }

    hw_device_t* device = nullptr;
    err = module->methods->open(module, nullptr, &device);
    if (err) {
        ALOGE("Can't open fingerprint methods, error: %d", err);
        return nullptr;
    }

    if (device->version != kVersion) {
        ALOGE("Wrong fingerprint version, expected %d, got %d", kVersion, device->version);
        return nullptr;
    }

    auto fpDevice = reinterpret_cast<fingerprint_device_t*>(device);
    err = fpDevice->set_notify(fpDevice, Fingerprint::notify);
    if (err) {
        ALOGE("Can't register fingerprint module callback, error: %d", err);
        return nullptr;
    }

    return fpDevice;
}

void Fingerprint::notify(const fingerprint_msg_t* msg) {
    if (!sInstance || !sInstance->mSession || sInstance->mSession->isClosed()) {
        ALOGE("Receiving callbacks before a session is opened");
        return;
    }

    sInstance->mSession->notify(msg);
}

ndk::ScopedAStatus Fingerprint::getSensorProps(std::vector<SensorProps>* out) {
    SensorProps props;
    props.commonProps.sensorId = FingerprintHalProperties::sensor_id().value_or(0);
    props.commonProps.sensorStrength = static_cast<common::SensorStrength>(
            FingerprintHalProperties::sensor_strength().value_or(
                    static_cast<int32_t>(common::SensorStrength::STRONG)));
    props.commonProps.maxEnrollmentsPerUser = kMaxEnrollmentsPerUser;
    props.sensorType = getSensorType();
    props.sensorLocations = getSensorLocations();
    props.supportsNavigationGestures =
            FingerprintHalProperties::navigation_gesture().value_or(false);
    props.supportsDetectInteraction =
            FingerprintHalProperties::detect_interaction().value_or(false);

    *out = {props};
    return ndk::ScopedAStatus::ok();
}

ndk::ScopedAStatus Fingerprint::createSession(int32_t /*sensorId*/, int32_t userId,
                                              const std::shared_ptr<ISessionCallback>& cb,
                                              std::shared_ptr<ISession>* out) {
    CHECK(!mSession || mSession->isClosed()) << "Open session already exists!";

    mSession = SharedRefBase::make<Session>(mDevice, userId, cb, mLockoutTracker);
    mSession->linkToDeath(cb->asBinder().get());

    *out = mSession;
    return ndk::ScopedAStatus::ok();
}

}  // namespace aidl::android::hardware::biometrics::fingerprint
