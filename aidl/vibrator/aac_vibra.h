/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#pragma once

#include <cstdint>

extern "C" {
int aac_vibra_init(uint32_t* deviceType);
int aac_vibra_off();
int aac_vibra_setAmplitude(uint8_t amplitude);
}

void aac_vibra_looper_start();
int32_t aac_vibra_looper_post(const int32_t* pattern, int32_t patternLen, int32_t intervalMs,
                              int32_t looper, int32_t amplitude, int32_t frequency);
int32_t aac_vibra_looper_envelope(const int32_t* envelope, uint32_t envelopeLen, bool fast);
int32_t aac_vibra_looper_stopPerformHe();
