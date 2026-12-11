/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#include "Vibrator.h"

#include <android-base/logging.h>

#include <algorithm>
#include <array>
#include <chrono>
#include <cmath>
#include <optional>
#include <thread>

#include <unistd.h>

#include "aac_vibra.h"

namespace aidl {
namespace android {
namespace hardware {
namespace vibrator {

namespace {

// RichTap HE 1.0 pattern: a version word, then 17 words per event.
constexpr int32_t kHeVersion = 1;
constexpr int32_t kEventContinuous = 0x1000;
constexpr int32_t kEventTransient = 0x1001;
constexpr size_t kEventSize = 17;
constexpr int32_t kMaxEvents = 16;

constexpr int32_t kMaxAmplitude = 255;
constexpr int32_t kMaxIntensity = 100;
constexpr int32_t kTransientMs = 18;
constexpr int32_t kDoubleClickGapMs = 70;
constexpr int32_t kShortOnMaxMs = 55;
constexpr int32_t kRampMs = 5;
constexpr int32_t kCompositionDelayMaxMs = 1000;

// Vendor effects carry a RichTap resource name, e.g. "notification/oi!".
constexpr char kVendorEffectHe[] = "he";
// Or arm the HE that replaces the incoming call vibration, looping at the ringtone length.
constexpr char kVendorEffectRingtone[] = "ringtone";
constexpr char kVendorEffectRingtonePeriod[] = "ringtone_period_ms";

// Telecom rings with a 12 ms tick, another one 262 ms later, then 1 s pulses every 2 s.
constexpr int32_t kPulseTickMs = 12;
constexpr auto kPulseTickGapMin = std::chrono::milliseconds(200);
constexpr auto kPulseTickGapMax = std::chrono::milliseconds(350);
constexpr auto kPulseOffSlack = std::chrono::milliseconds(50);
constexpr auto kPulseGapMax = std::chrono::milliseconds(1200);

struct Transient {
    int32_t intensity;
    int32_t frequency;
};

struct CurvePoint {
    int32_t timeMs;
    int32_t intensity;
};

struct PrimitiveWaveform {
    int32_t durationMs;
    int32_t frequency;
    std::optional<std::array<CurvePoint, 4>> curve;
};

void addTransient(std::vector<int32_t>& pattern, int32_t timeMs, Transient transient) {
    pattern.insert(pattern.end(),
                   {kEventTransient, timeMs, transient.intensity, transient.frequency});
    pattern.resize(pattern.size() + kEventSize - 4);
}

void addContinuous(std::vector<int32_t>& pattern, int32_t timeMs, int32_t intensity,
                   const PrimitiveWaveform& waveform) {
    pattern.insert(pattern.end(), {kEventContinuous, timeMs, intensity, waveform.frequency,
                                   waveform.durationMs});
    for (const auto& point : *waveform.curve) {
        pattern.insert(pattern.end(), {point.timeMs, point.intensity, 0});
    }
}

// Stock plays effects from /vendor/etc/richtapresources/{weak,default,strong}/<effect>.he.
std::optional<Transient> effectTransient(Effect effect, EffectStrength strength) {
    bool texture = effect == Effect::TEXTURE_TICK;
    switch (strength) {
        case EffectStrength::LIGHT:
            return Transient{95, 75};
        case EffectStrength::MEDIUM:
            return texture ? Transient{100, 75} : Transient{100, 65};
        case EffectStrength::STRONG:
            return texture ? Transient{100, 65} : Transient{95, 55};
        default:
            return std::nullopt;
    }
}

// Stock plays short on() requests as a single pulse, softer as the request gets longer.
Transient shortOnTransient(int32_t timeoutMs) {
    if (timeoutMs <= 15) return {100, 95};
    if (timeoutMs <= 25) return {100, 85};
    if (timeoutMs <= 35) return {100, 75};
    if (timeoutMs <= 45) return {85, 65};
    return {100, 55};
}

std::optional<PrimitiveWaveform> primitiveWaveform(CompositePrimitive primitive) {
    switch (primitive) {
        case CompositePrimitive::NOOP:
            return PrimitiveWaveform{0, 0, std::nullopt};
        case CompositePrimitive::CLICK:
            return PrimitiveWaveform{kTransientMs, 65, std::nullopt};
        case CompositePrimitive::LIGHT_TICK:
            return PrimitiveWaveform{kTransientMs, 85, std::nullopt};
        // Slider drags chain five of these, which should blend into one swell like stock.
        case CompositePrimitive::LOW_TICK:
            return PrimitiveWaveform{12, 56, {{{{0, 0}, {3, 100}, {9, 100}, {12, 0}}}}};
        case CompositePrimitive::THUD:
            return PrimitiveWaveform{80, 30, {{{{0, 0}, {10, 100}, {40, 50}, {80, 0}}}}};
        case CompositePrimitive::SPIN:
            return PrimitiveWaveform{150, 50, {{{{0, 0}, {50, 100}, {100, 100}, {150, 0}}}}};
        case CompositePrimitive::QUICK_RISE:
            return PrimitiveWaveform{100, 50, {{{{0, 0}, {60, 40}, {95, 100}, {100, 0}}}}};
        case CompositePrimitive::SLOW_RISE:
            return PrimitiveWaveform{300, 40, {{{{0, 0}, {200, 40}, {295, 100}, {300, 0}}}}};
        case CompositePrimitive::QUICK_FALL:
            return PrimitiveWaveform{80, 50, {{{{0, 0}, {5, 100}, {40, 40}, {80, 0}}}}};
        default:
            return std::nullopt;
    }
}

void notifyComplete(const std::shared_ptr<IVibratorCallback>& callback, int32_t delayMs) {
    if (callback == nullptr) return;

    std::thread([callback, delayMs] {
        std::this_thread::sleep_for(std::chrono::milliseconds(delayMs));
        callback->onComplete();
    }).detach();
}

int32_t vendorAmplitude(const VendorEffect& effect) {
    return std::clamp<int32_t>(std::lround(kMaxAmplitude * effect.scale * effect.vendorScale), 1,
                               kMaxAmplitude);
}

}  // namespace

bool Vibrator::init() {
    if (mInitialized) return true;

    uint32_t deviceType;
    int ret = aac_vibra_init(&deviceType);
    if (ret) {
        LOG(ERROR) << "Failed to initialize RichTap: " << ret;
        return false;
    }

    aac_vibra_looper_start();
    mInitialized = true;
    return true;
}

ndk::ScopedAStatus Vibrator::play(const std::vector<int32_t>& pattern, int32_t durationMs,
                                  const std::shared_ptr<IVibratorCallback>& callback) {
    stopHe();
    if (pattern.size() > 1) {
        if (!init()) return ndk::ScopedAStatus::fromExceptionCode(EX_ILLEGAL_STATE);

        int32_t ret = aac_vibra_looper_post(pattern.data(), pattern.size(), 0, 1, kMaxAmplitude, 0);
        if (ret < 0) {
            LOG(ERROR) << "Failed to play pattern: " << ret;
            return ndk::ScopedAStatus::fromExceptionCode(EX_SERVICE_SPECIFIC);
        }
        durationMs = std::max(durationMs, ret);
    }

    notifyComplete(callback, durationMs);
    return ndk::ScopedAStatus::ok();
}

void Vibrator::playHe(const HeEffect& effect, int32_t amplitude,
                      const std::shared_ptr<IVibratorCallback>& callback) {
    std::lock_guard lock(mHeLock);
    playHeLocked(effect, amplitude, 0, callback);
}

void Vibrator::playHeLocked(const HeEffect& effect, int32_t amplitude, int32_t periodMs,
                            const std::shared_ptr<IVibratorCallback>& callback) {
    uint64_t generation = ++mHeGeneration;
    mHeCv.notify_all();

    std::thread([this, effect, amplitude, periodMs, callback, generation] {
        auto start = std::chrono::steady_clock::now();
        auto stopped = [this, generation] { return mHeGeneration != generation; };
        std::unique_lock lock(mHeLock);
        for (;;) {
            for (const auto& pattern : effect.patterns) {
                if (mHeCv.wait_until(lock,
                                     start + std::chrono::milliseconds(pattern.absoluteTimeMs),
                                     stopped)) {
                    return;
                }
                auto package = hePackage(pattern, getpid(), ++mHeSequence);
                aac_vibra_looper_post(package.data(), package.size(), 0, 1, amplitude, 0);
            }
            if (periodMs <= 0) break;
            start += std::chrono::milliseconds(periodMs);
        }
        if (mHeCv.wait_until(lock, start + std::chrono::milliseconds(effect.durationMs),
                             stopped)) {
            return;
        }
        lock.unlock();
        if (callback != nullptr) callback->onComplete();
    }).detach();
}

void Vibrator::stopHe() {
    std::lock_guard lock(mHeLock);
    stopHeLocked();
}

void Vibrator::stopHeLocked() {
    ++mHeGeneration;
    mRingState = RingState::IDLE;
    mHeCv.notify_all();
}

void Vibrator::stopRingAfter(std::chrono::milliseconds delay) {
    uint64_t token = mRingToken;
    std::thread([this, delay, token] {
        std::this_thread::sleep_for(delay);
        std::lock_guard lock(mHeLock);
        if (mRingToken != token || mRingState == RingState::IDLE) return;
        stopHeLocked();
        aac_vibra_off();
    }).detach();
}

// Plays the armed ringtone HE in place of Telecom's ring vibration, like stock.
bool Vibrator::substituteRing(int32_t timeoutMs) {
    std::lock_guard lock(mHeLock);
    if (!mRingtone) return false;

    auto now = std::chrono::steady_clock::now();
    switch (mRingState) {
        case RingState::IDLE:
            if (timeoutMs != kPulseTickMs || !init()) return false;
            playHeLocked(*mRingtone, kMaxAmplitude,
                         mRingtonePeriodMs > 0 ? mRingtonePeriodMs : mRingtone->durationMs,
                         nullptr);
            mRingState = RingState::PENDING;
            mRingStart = now;
            ++mRingToken;
            stopRingAfter(kPulseTickGapMax);
            break;
        case RingState::PENDING:
            if (timeoutMs != kPulseTickMs || now - mRingStart < kPulseTickGapMin) {
                stopHeLocked();
                return false;
            }
            mRingState = RingState::PLAYING;
            ++mRingToken;
            break;
        case RingState::PLAYING:
            ++mRingToken;
            break;
    }
    mRingOnEnd = now + std::chrono::milliseconds(timeoutMs);
    return true;
}

// Telecom turns the vibrator off after each pulse, so only stop when it isn't coming back.
bool Vibrator::keepRing() {
    std::lock_guard lock(mHeLock);
    if (mRingState == RingState::IDLE) return false;

    auto now = std::chrono::steady_clock::now();
    if (now < mRingOnEnd - kPulseOffSlack || now > mRingOnEnd + kPulseOffSlack) return false;

    if (mRingState == RingState::PLAYING) stopRingAfter(kPulseGapMax);
    return true;
}

ndk::ScopedAStatus Vibrator::getCapabilities(int32_t* _aidl_return) {
    *_aidl_return = IVibrator::CAP_ON_CALLBACK | IVibrator::CAP_PERFORM_CALLBACK |
                    IVibrator::CAP_AMPLITUDE_CONTROL | IVibrator::CAP_COMPOSE_EFFECTS |
                    IVibrator::CAP_PERFORM_VENDOR_EFFECTS;
    return ndk::ScopedAStatus::ok();
}

ndk::ScopedAStatus Vibrator::off() {
    if (keepRing()) return ndk::ScopedAStatus::ok();

    stopHe();
    if (!mInitialized) return ndk::ScopedAStatus::ok();

    int ret = aac_vibra_off();
    if (ret) {
        LOG(ERROR) << "Failed to turn off: " << ret;
        return ndk::ScopedAStatus::fromExceptionCode(EX_SERVICE_SPECIFIC);
    }
    return ndk::ScopedAStatus::ok();
}

ndk::ScopedAStatus Vibrator::on(int32_t timeoutMs,
                                const std::shared_ptr<IVibratorCallback>& callback) {
    if (timeoutMs <= 0) return ndk::ScopedAStatus::fromExceptionCode(EX_ILLEGAL_ARGUMENT);

    if (substituteRing(timeoutMs)) {
        notifyComplete(callback, timeoutMs);
        return ndk::ScopedAStatus::ok();
    }

    if (timeoutMs <= kShortOnMaxMs) {
        std::vector<int32_t> pattern{kHeVersion};
        addTransient(pattern, 0, shortOnTransient(timeoutMs));
        return play(pattern, timeoutMs, callback);
    }

    stopHe();
    if (!init()) return ndk::ScopedAStatus::fromExceptionCode(EX_ILLEGAL_STATE);

    // Points of {time, intensity, frequency}.
    const std::array<int32_t, 12> envelope = {
            0, 0, 0,
            kRampMs, kMaxIntensity, 0,
            timeoutMs - kRampMs, kMaxIntensity, 0,
            timeoutMs, 0, 0,
    };
    aac_vibra_setAmplitude(kMaxAmplitude);
    int32_t ret = aac_vibra_looper_envelope(envelope.data(), envelope.size(), true);
    if (ret < 0) {
        LOG(ERROR) << "Failed to play envelope: " << ret;
        return ndk::ScopedAStatus::fromExceptionCode(EX_SERVICE_SPECIFIC);
    }

    notifyComplete(callback, timeoutMs);
    return ndk::ScopedAStatus::ok();
}

ndk::ScopedAStatus Vibrator::perform(Effect effect, EffectStrength strength,
                                     const std::shared_ptr<IVibratorCallback>& callback,
                                     int32_t* _aidl_return) {
    std::vector<Effect> supported;
    getSupportedEffects(&supported);
    if (std::find(supported.begin(), supported.end(), effect) == supported.end()) {
        return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
    }

    auto transient = effectTransient(effect, strength);
    if (!transient) return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);

    std::vector<int32_t> pattern{kHeVersion};
    addTransient(pattern, 0, *transient);
    int32_t durationMs = kTransientMs;
    if (effect == Effect::DOUBLE_CLICK) {
        addTransient(pattern, kDoubleClickGapMs, *transient);
        durationMs += kDoubleClickGapMs;
    }

    *_aidl_return = durationMs;
    return play(pattern, durationMs, callback);
}

ndk::ScopedAStatus Vibrator::getSupportedEffects(std::vector<Effect>* _aidl_return) {
    *_aidl_return = {Effect::CLICK,       Effect::DOUBLE_CLICK, Effect::TICK,
                     Effect::THUD,        Effect::POP,          Effect::HEAVY_CLICK,
                     Effect::TEXTURE_TICK};
    return ndk::ScopedAStatus::ok();
}

ndk::ScopedAStatus Vibrator::setAmplitude(float amplitude) {
    if (amplitude <= 0.0f || amplitude > 1.0f) {
        return ndk::ScopedAStatus::fromExceptionCode(EX_ILLEGAL_ARGUMENT);
    }
    if (!init()) return ndk::ScopedAStatus::fromExceptionCode(EX_ILLEGAL_STATE);

    {
        std::lock_guard lock(mHeLock);
        if (mRingState != RingState::IDLE) return ndk::ScopedAStatus::ok();
    }

    int ret = aac_vibra_setAmplitude(std::lround(amplitude * kMaxAmplitude));
    if (ret) {
        LOG(ERROR) << "Failed to set amplitude: " << ret;
        return ndk::ScopedAStatus::fromExceptionCode(EX_SERVICE_SPECIFIC);
    }
    return ndk::ScopedAStatus::ok();
}

ndk::ScopedAStatus Vibrator::setExternalControl(bool /* enabled */) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus Vibrator::getCompositionDelayMax(int32_t* maxDelayMs) {
    *maxDelayMs = kCompositionDelayMaxMs;
    return ndk::ScopedAStatus::ok();
}

ndk::ScopedAStatus Vibrator::getCompositionSizeMax(int32_t* maxSize) {
    *maxSize = kMaxEvents;
    return ndk::ScopedAStatus::ok();
}

ndk::ScopedAStatus Vibrator::getSupportedPrimitives(std::vector<CompositePrimitive>* supported) {
    *supported = {CompositePrimitive::NOOP,       CompositePrimitive::CLICK,
                  CompositePrimitive::THUD,       CompositePrimitive::SPIN,
                  CompositePrimitive::QUICK_RISE, CompositePrimitive::SLOW_RISE,
                  CompositePrimitive::QUICK_FALL, CompositePrimitive::LIGHT_TICK,
                  CompositePrimitive::LOW_TICK};
    return ndk::ScopedAStatus::ok();
}

ndk::ScopedAStatus Vibrator::getPrimitiveDuration(CompositePrimitive primitive,
                                                  int32_t* durationMs) {
    auto waveform = primitiveWaveform(primitive);
    if (!waveform) return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);

    *durationMs = waveform->durationMs;
    return ndk::ScopedAStatus::ok();
}

ndk::ScopedAStatus Vibrator::compose(const std::vector<CompositeEffect>& composite,
                                     const std::shared_ptr<IVibratorCallback>& callback) {
    if (composite.empty() || composite.size() > kMaxEvents) {
        return ndk::ScopedAStatus::fromExceptionCode(EX_ILLEGAL_ARGUMENT);
    }

    std::vector<int32_t> pattern{kHeVersion};
    int32_t timeMs = 0;
    for (const auto& effect : composite) {
        if (effect.delayMs < 0 || effect.delayMs > kCompositionDelayMaxMs ||
            effect.scale < 0.0f || effect.scale > 1.0f) {
            return ndk::ScopedAStatus::fromExceptionCode(EX_ILLEGAL_ARGUMENT);
        }

        auto waveform = primitiveWaveform(effect.primitive);
        if (!waveform) return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);

        timeMs += effect.delayMs;
        int32_t intensity = std::lround(effect.scale * kMaxIntensity);
        if (intensity > 0 && waveform->durationMs > 0) {
            if (waveform->curve) {
                addContinuous(pattern, timeMs, intensity, *waveform);
            } else {
                addTransient(pattern, timeMs, {intensity, waveform->frequency});
            }
        }
        timeMs += waveform->durationMs;
    }

    return play(pattern, timeMs, callback);
}

ndk::ScopedAStatus Vibrator::getSupportedAlwaysOnEffects(std::vector<Effect>* /* _aidl_return */) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus Vibrator::alwaysOnEnable(int32_t /* id */, Effect /* effect */,
                                            EffectStrength /* strength */) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus Vibrator::alwaysOnDisable(int32_t /* id */) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus Vibrator::getResonantFrequency(float* /* resonantFreqHz */) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus Vibrator::getQFactor(float* /* qFactor */) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus Vibrator::getFrequencyResolution(float* /* freqResolutionHz */) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus Vibrator::getFrequencyMinimum(float* /* freqMinimumHz */) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus Vibrator::getBandwidthAmplitudeMap(std::vector<float>* /* _aidl_return */) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus Vibrator::getPwlePrimitiveDurationMax(int32_t* /* durationMs */) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus Vibrator::getPwleCompositionSizeMax(int32_t* /* maxSize */) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus Vibrator::getSupportedBraking(std::vector<Braking>* /* supported */) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus Vibrator::composePwle(const std::vector<PrimitivePwle>& /* composite */,
                                         const std::shared_ptr<IVibratorCallback>& /* callback */) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus Vibrator::performVendorEffect(
        const VendorEffect& vendorEffect, const std::shared_ptr<IVibratorCallback>& callback) {
    if (vendorEffect.scale <= 0.0f || vendorEffect.vendorScale <= 0.0f) {
        return ndk::ScopedAStatus::fromExceptionCode(EX_ILLEGAL_ARGUMENT);
    }

    std::string name;
    if (vendorEffect.vendorData.getString(kVendorEffectRingtone, &name)) {
        int32_t periodMs = 0;
        vendorEffect.vendorData.getInt(kVendorEffectRingtonePeriod, &periodMs);
        return armRingtone(name, periodMs, callback);
    }
    if (!vendorEffect.vendorData.getString(kVendorEffectHe, &name)) {
        return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
    }

    auto effect = loadHeEffect(name);
    if (!effect) return ndk::ScopedAStatus::fromExceptionCode(EX_ILLEGAL_ARGUMENT);
    if (!init()) return ndk::ScopedAStatus::fromExceptionCode(EX_ILLEGAL_STATE);

    playHe(*effect, vendorAmplitude(vendorEffect), callback);
    return ndk::ScopedAStatus::ok();
}

ndk::ScopedAStatus Vibrator::armRingtone(const std::string& name, int32_t periodMs,
                                         const std::shared_ptr<IVibratorCallback>& callback) {
    std::optional<HeEffect> effect;
    if (!name.empty()) {
        effect = loadHeEffect(name);
        if (!effect) return ndk::ScopedAStatus::fromExceptionCode(EX_ILLEGAL_ARGUMENT);
    }

    {
        std::lock_guard lock(mHeLock);
        mRingtone = std::move(effect);
        mRingtonePeriodMs = periodMs;
    }

    notifyComplete(callback, 0);
    return ndk::ScopedAStatus::ok();
}

ndk::ScopedAStatus Vibrator::getFrequencyToOutputAccelerationMap(
        std::vector<FrequencyAccelerationMapEntry>* /* _aidl_return */) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus Vibrator::getPwleV2PrimitiveDurationMaxMillis(int32_t* /* maxDurationMs */) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus Vibrator::getPwleV2CompositionSizeMax(int32_t* /* maxSize */) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus Vibrator::getPwleV2PrimitiveDurationMinMillis(int32_t* /* minDurationMs */) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus Vibrator::composePwleV2(
        const CompositePwleV2& /* composite */,
        const std::shared_ptr<IVibratorCallback>& /* callback */) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

}  // namespace vibrator
}  // namespace hardware
}  // namespace android
}  // namespace aidl
