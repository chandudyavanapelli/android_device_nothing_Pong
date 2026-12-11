/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#pragma once

#include <cstdint>
#include <optional>
#include <string>
#include <vector>

namespace aidl {
namespace android {
namespace hardware {
namespace vibrator {

// A RichTap HE 2.0 pattern, with its events in the RichTap core 24 encoding.
struct HePattern {
    int32_t absoluteTimeMs;
    int32_t eventCount;
    std::vector<int32_t> events;
};

struct HeEffect {
    std::vector<HePattern> patterns;
    int32_t durationMs;
};

// Loads /vendor/etc/richtapresources/<name>.he.
std::optional<HeEffect> loadHeEffect(const std::string& name);

// Packs a single pattern the way the RichTap SDK sends it, tagged with a sender id.
std::vector<int32_t> hePackage(const HePattern& pattern, int32_t senderPid, int32_t senderSeq);

}  // namespace vibrator
}  // namespace hardware
}  // namespace android
}  // namespace aidl
