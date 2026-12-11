/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#include "HeEffect.h"

#include <android-base/file.h>
#include <android-base/logging.h>
#include <json/reader.h>

#include <algorithm>
#include <memory>

namespace aidl {
namespace android {
namespace hardware {
namespace vibrator {

namespace {

constexpr char kResourceDir[] = "/vendor/etc/richtapresources/";

constexpr int32_t kHeVersion = 2;
constexpr int32_t kEventContinuous = 0x1000;
constexpr int32_t kEventTransient = 0x1001;
constexpr int32_t kTransientParams = 5;
constexpr int32_t kTransientMs = 48;
constexpr int32_t kDefaultFrequency = 56;
constexpr Json::ArrayIndex kMaxEvents = 16;
constexpr Json::ArrayIndex kMinCurvePoints = 4;
constexpr Json::ArrayIndex kMaxCurvePoints = 16;

// Returns the end time of the event, or -1 if it can't be played.
int32_t encodeEvent(const Json::Value& event, std::vector<int32_t>& out) {
    const std::string type = event["Type"].asString();
    const Json::Value& params = event["Parameters"];
    int32_t index = event["Index"].asInt();
    int32_t relativeTime = event["RelativeTime"].asInt();
    int32_t intensity = params["Intensity"].asInt();
    int32_t frequency = params["Frequency"].asInt();

    if (type == "transient") {
        out.insert(out.end(), {kEventTransient, kTransientParams, index, relativeTime, intensity,
                               frequency, kTransientMs});
        return relativeTime + kTransientMs;
    }

    if (type != "continuous") return -1;

    const Json::Value& curve = params["Curve"];
    if (curve.size() < kMinCurvePoints || curve.size() > kMaxCurvePoints) return -1;

    int32_t duration = event["Duration"].asInt();
    bool defaultFrequency = frequency == -1;
    out.insert(out.end(), {kEventContinuous, static_cast<int32_t>(curve.size() * 3 + 6), index,
                           relativeTime, intensity,
                           defaultFrequency ? kDefaultFrequency : frequency, duration,
                           static_cast<int32_t>(curve.size())});
    for (const auto& point : curve) {
        out.insert(out.end(), {point["Time"].asInt(),
                               static_cast<int32_t>(point["Intensity"].asDouble() * 100),
                               defaultFrequency ? 0 : point["Frequency"].asInt()});
    }
    return relativeTime + duration;
}

}  // namespace

std::optional<HeEffect> loadHeEffect(const std::string& name) {
    if (name.empty() || name.find("..") != std::string::npos) return std::nullopt;

    std::string path = kResourceDir + name + ".he";
    std::string content;
    if (!::android::base::ReadFileToString(path, &content)) {
        LOG(ERROR) << "Failed to read " << path;
        return std::nullopt;
    }

    Json::Value root;
    std::string errors;
    std::unique_ptr<Json::CharReader> reader(Json::CharReaderBuilder().newCharReader());
    if (!reader->parse(content.data(), content.data() + content.size(), &root, &errors) ||
        root["Metadata"]["Version"].asInt() != kHeVersion) {
        LOG(ERROR) << "Invalid HE 2.0 file " << path << ": " << errors;
        return std::nullopt;
    }

    HeEffect effect{{}, 0};
    for (const auto& item : root["PatternList"]) {
        HePattern pattern{item["AbsoluteTime"].asInt(), 0, {}};
        int32_t endMs = 0;
        const Json::Value& events = item["Pattern"];
        for (Json::ArrayIndex i = 0; i < std::min(events.size(), kMaxEvents); i++) {
            int32_t eventEndMs = encodeEvent(events[i]["Event"], pattern.events);
            if (eventEndMs < 0) continue;
            pattern.eventCount++;
            endMs = std::max(endMs, eventEndMs);
        }
        if (pattern.eventCount == 0) continue;

        effect.durationMs = std::max(effect.durationMs, pattern.absoluteTimeMs + endMs);
        effect.patterns.push_back(std::move(pattern));
    }

    if (effect.patterns.empty()) return std::nullopt;

    std::sort(effect.patterns.begin(), effect.patterns.end(),
              [](const auto& a, const auto& b) { return a.absoluteTimeMs < b.absoluteTimeMs; });
    return effect;
}

std::vector<int32_t> hePackage(const HePattern& pattern, int32_t senderPid, int32_t senderSeq) {
    // Header with one pattern, which starts as soon as the package is posted.
    std::vector<int32_t> package{kHeVersion, kHeVersion, senderPid, senderSeq, (1 << 16) | 1,
                                 0,          0,          pattern.eventCount};
    package.insert(package.end(), pattern.events.begin(), pattern.events.end());
    return package;
}

}  // namespace vibrator
}  // namespace hardware
}  // namespace android
}  // namespace aidl
