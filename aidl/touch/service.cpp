/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#define LOG_TAG "vendor.lineage.touch-service.nt.pong"

#include "EdgeRejection.h"

#include <android-base/logging.h>
#include <android/binder_manager.h>
#include <android/binder_process.h>

using aidl::vendor::nothing::hardware::touch::EdgeRejection;

int main() {
    ABinderProcess_setThreadPoolMaxThreadCount(0);

    std::shared_ptr<EdgeRejection> er = ndk::SharedRefBase::make<EdgeRejection>();

    const std::string erInstance = std::string(EdgeRejection::descriptor) + "/default";
    binder_status_t status = AServiceManager_addService(er->asBinder().get(), erInstance.c_str());
    CHECK_EQ(status, STATUS_OK) << "Failed to add service " << erInstance << " " << status;

    ABinderProcess_joinThreadPool();
    return EXIT_FAILURE;  // should not reach
}
