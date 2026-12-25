/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.android.server.multisensory.repository;

import android.annotation.Hide;
import android.annotation.NonNull;
import android.annotation.Nullable;
import android.content.ContentResolver;
import android.os.Vibrator;
import android.os.multisensory.MultisensoryManager;
import android.provider.Settings;
import android.util.SparseArray;

import com.android.server.multisensory.repository.haptics.MultisensoryComposedEffect;
import com.android.server.multisensory.repository.haptics.MultisensoryHapticEffect;
import com.android.server.multisensory.repository.sound.MultisensorySoundData;

import java.util.Objects;

/**
 * The repository that contains and manages multisensory data
 */
@Hide
public class MultisensoryRepository {

    private final SparseArray<MultisensoryHapticEffect> mHapticEffects = new SparseArray<>();
    private final SparseArray<String> mSoundEffects = new SparseArray<>();

    /**
     * Initialize the repository by loading all audio and haptic data.
     *
     * @param deviceVibrator The device vibrator for haptic information.
     * @param contentResolver A content resolver to resolve audio URIs.
     */
    public void initialize(
            @NonNull Vibrator deviceVibrator, @NonNull ContentResolver contentResolver) {

        // Generate all data and store in memory for fast retrieval using token constants as ids.
        int[] tokens = MultisensoryManager.getMultisensoryTokens();
        for (int token : tokens) {
            mHapticEffects.put(
                    token,
                    MultisensoryComposedEffect.createHapticEffect(
                            token,
                            deviceVibrator.getInfo(),
                            deviceVibrator.getEnvelopeEffectInfo()));
            mSoundEffects.put(token, readSoundUri(token, contentResolver));
        }
    }

    private static @Nullable String readSoundUri(
            @MultisensoryManager.Token int token, @NonNull ContentResolver contentResolver) {
        String soundResource = MultisensorySoundData.getSoundNameForToken(token);
        return soundResource != null
                ? Settings.Global.getString(contentResolver, soundResource) : null;
    }

    /**
     * Read the audio resource of a token again, after its setting changed.
     *
     * @return whether it is another one now.
     */
    public boolean reloadSoundEffect(
            @MultisensoryManager.Token int token, @NonNull ContentResolver contentResolver) {
        String soundUri = readSoundUri(token, contentResolver);
        if (Objects.equals(soundUri, mSoundEffects.get(token))) return false;
        // The key is there since initialize(), so this only swaps the value under its readers
        mSoundEffects.put(token, soundUri);
        return true;
    }

    /** Get the haptic effect for a given token */
    public @NonNull MultisensoryHapticEffect getHapticEffect(@MultisensoryManager.Token int token) {
        return mHapticEffects.get(token);
    }

    /** Get the audio resource for a given token */
    public @Nullable String getSoundEffect(@MultisensoryManager.Token int token) {
        return mSoundEffects.get(token);
    }
}
