/* Sonic library
   Copyright 2010
   Bill Cox
   This file is part of the Sonic library.

   This file is licensed under the Apache License, Version 2.0 (the "License");
   you may not use this file except in compliance with the License.
   You may obtain a copy of the License at

    http://www.apache.org/licenses/LICENSE-2.0

   Unless required by applicable law or agreed to in writing, software
   distributed under the License is distributed on an "AS IS" BASIS,
   WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
   See the License for the specific language governing permissions and
   limitations under the License. */

package org.vinuxproject.sonic;

public class Sonic {

    private static final int SONIC_MIN_PITCH = 65;
    private static final int SONIC_MAX_PITCH = 400;
    private static final int SONIC_AMDF_FREQ = 4000;

    private short inputBuffer[];
    private short outputBuffer[];
    private short pitchBuffer[];
    private short downSampleBuffer[];
    private float speed;
    private float volume;
    private float pitch;
    private float rate;
    private int oldRatePosition;
    private int newRatePosition;
    private boolean useChordPitch;
    private int quality;
    private int numChannels;
    private int inputPeriod;
    private int outputPeriod;
    private int minPeriod;
    private int maxPeriod;
    private int amdfPeriod;
    private int inputBufferSlots;
    private int inputBufferFill;
    private int outputBufferSlots;
    private int outputBufferFill;
    private int pitchBufferSlots;
    private int pitchBufferFill;
    private int numInputSamples;
    private int numOutputSamples;
    private int numPitchSamples;
    private int sampleRate;
    private int prevPeriod;
    private int prevMinDiff;

    // Resize the short array.  In practice, the array should always grow.
    private short[] resize(short[] oldArray, int newLength) {
        newLength *= numChannels;
        short[] newArray = new short[newLength];
        int length = oldArray.length <= newLength? oldArray.length : newLength;

        System.arraycopy(oldArray, 0, newArray, 0, length);
        return newArray;
    }

    // Move indices in the input buffer to the left.
    private void moveInputSamplesToOutput(int position) {
        int numSamples = inputBufferFill - position;

        if(numOutputSamples + position > outputBufferSlots) {
            outputBufferSlots += (outputBufferSlots >> 1) + position;
            outputBuffer = resize(outputBuffer, outputBufferSlots);
        }
        System.arraycopy(inputBuffer, numInputSamples*numChannels, outputBuffer, numOutputSamples*numChannels, position*numChannels);
        numOutputSamples += position;
        System.arraycopy(inputBuffer, (numInputSamples + position)*numChannels, inputBuffer, numInputSamples*numChannels, numSamples*numChannels);
        inputBufferFill -= position;
    }

    // Copy indices from the input buffer to the output buffer.
    private void copyInputSamplesToOutput(int position, int numSamples) {
        if(numOutputSamples + numSamples > outputBufferSlots) {
            outputBufferSlots += (outputBufferSlots >> 1) + numSamples;
            outputBuffer = resize(outputBuffer, outputBufferSlots);
        }
        System.arraycopy(inputBuffer, (numInputSamples + position)*numChannels, outputBuffer, numOutputSamples*numChannels, numSamples*numChannels);
        numOutputSamples += numSamples;
    }

    // Remove samples from the input buffer.
    private void removeInputSamples(int position) {
        int numSamples = inputBufferFill - position;

        System.arraycopy(inputBuffer, (numInputSamples + position)*numChannels, inputBuffer, numInputSamples*numChannels, numSamples*numChannels);
        inputBufferFill -= position;
    }

    // Create a sonic stream.
    public Sonic(int sampleRate, int numChannels) {
        this.sampleRate = sampleRate;
        this.numChannels = numChannels;
        inputPeriod = sampleRate/SONIC_AMDF_FREQ;
        minPeriod = sampleRate/SONIC_MAX_PITCH;
        maxPeriod = sampleRate/SONIC_MIN_PITCH;
        amdfPeriod = sampleRate/SONIC_AMDF_FREQ;
        inputBufferSlots = maxPeriod;
        inputBuffer = new short[maxPeriod*numChannels];
        outputBufferSlots = maxPeriod;
        outputBuffer = new short[maxPeriod*numChannels];
        pitchBufferSlots = maxPeriod;
        pitchBuffer = new short[maxPeriod*numChannels];
        downSampleBuffer = new short[maxPeriod];
        speed = 1.0f;
        pitch = 1.0f;
        volume = 1.0f;
        rate = 1.0f;
        oldRatePosition = 0;
        newRatePosition = 0;
        useChordPitch = false;
        quality = 0;
    }

    // Get the speed of the stream.
    public float getSpeed() {
        return speed;
    }

    // Set the speed of the stream.
    public void setSpeed(float speed) {
        this.speed = speed;
    }

    // Get the pitch of the stream.
    public float getPitch() {
        return pitch;
    }

    // Set the pitch of the stream.
    public void setPitch(float pitch) {
        this.pitch = pitch;
    }

    // Get the rate of the stream.
    public float getRate() {
        return rate;
    }

    // Set the rate of the stream.
    public void setRate(float rate) {
        this.rate = rate;
        oldRatePosition = 0;
        newRatePosition = 0;
    }

    // Get the volume of the stream.
    public float getVolume() {
        return volume;
    }

    // Set the volume of the stream.
    public void setVolume(float volume) {
        this.volume = volume;
    }

    // Get the chord pitch setting.
    public boolean getChordPitch() {
        return useChordPitch;
    }

    // Set the chord pitch setting.
    public void setChordPitch(boolean useChordPitch) {
        this.useChordPitch = useChordPitch;
    }

    // Get the quality setting.
    public int getQuality() {
        return quality;
    }

    // Set the quality setting.
    public void setQuality(int quality) {
        this.quality = quality;
    }

    // Get the sample rate of the stream.
    public int getSampleRate() {
        return sampleRate;
    }

    // Set the sample rate of the stream.
    public void setSampleRate(int sampleRate) {
        this.sampleRate = sampleRate;
    }

    // Get the number of channels.
    public int getNumChannels() {
        return numChannels;
    }

    // Set the number of channels.
    public void setNumChannels(int numChannels) {
        this.numChannels = numChannels;
    }

    // Square the difference between two periodic samples.
    private int overlapAdd(int numSamples, int numChannels, short out[], int outPos, short rampDown[], int rampDownPos,
                short rampUp[], int rampUpPos) {
        for(int i = 0; i < numChannels; i++) {
            for(int j = 0; j < numSamples; j++) {
                short down = rampDown[(rampDownPos + j)*numChannels + i];
                short up = rampUp[(rampUpPos + j)*numChannels + i];
                out[(outPos + j)*numChannels + i] = (short)((down*(numSamples - j) + up*j)/numSamples);
            }
        }
        return numSamples;
    }

    // Just low-pass filter the image.  This is a very simple downsampler, but
    // it's enough for AMDF pitch detection.
    private void downSampleInput(short samples[], int position, int skip) {
        int numSamples = amdfPeriod/skip;
        int samplesPerValue = numChannels*skip;

        for(int i = 0; i < numSamples; i++) {
            int value = 0;
            for(int j = 0; j < samplesPerValue; j++) {
                value += samples[(position + i*skip)*numChannels + j];
            }
            value /= samplesPerValue;
            downSampleBuffer[i] = (short)value;
        }
    }

    // Find the period of the input.  Actually, this returns the period of the
    // AMDF minimum.
    private int findPitchPeriodInRange(short samples[], int position, int minPeriod, int maxPeriod) {
        int bestPeriod = 0, worstPeriod = 255;
        int minDiff = 1, maxDiff = 0;
        int skip = 1;

        if(sampleRate > SONIC_AMDF_FREQ && quality == 0) {
            skip = sampleRate/SONIC_AMDF_FREQ;
        }
        if(numChannels == 1 && skip == 1) {
            for(int period = minPeriod; period <= maxPeriod; period++) {
                int diff = 0;
                for(int i = 0; i < period; i++) {
                    short s1 = samples[position + i];
                    short s2 = samples[position + period + i];
                    diff += s1 >= s2? s1 - s2 : s2 - s1;
                }
                if(diff*bestPeriod < minDiff*period) {
                    minDiff = diff;
                    bestPeriod = period;
                }
                if(diff*worstPeriod > maxDiff*period) {
                    maxDiff = diff;
                    worstPeriod = period;
                }
            }
        } else {
            downSampleInput(samples, position, skip);
            for(int period = minPeriod/skip; period <= maxPeriod/skip; period++) {
                int diff = 0;
                for(int i = 0; i < period; i++) {
                    short s1 = downSampleBuffer[i];
                    short s2 = downSampleBuffer[period + i];
                    diff += s1 >= s2? s1 - s2 : s2 - s1;
                }
                if(diff*bestPeriod < minDiff*period) {
                    minDiff = diff;
                    bestPeriod = period;
                }
                if(diff*worstPeriod > maxDiff*period) {
                    maxDiff = diff;
                    worstPeriod = period;
                }
            }
            bestPeriod *= skip;
        }
        prevMinDiff = minDiff;
        prevPeriod = bestPeriod;
        return bestPeriod;
    }

    // Overlap two periodic signals.
    private boolean prevPeriodBetter(int minDiff, int period, boolean preferNewPeriod) {
        if(minDiff == 0 || prevPeriod == 0) {
            return false;
        }
        if(preferNewPeriod) {
            if(minDiff > prevMinDiff*3) {
                // Potential glitch.
                return false;
            }
            if(minDiff*2 <= prevMinDiff*3) {
                return false;
            }
        } else {
            if(minDiff <= prevMinDiff) {
                return false;
            }
        }
        return true;
    }

    // Find the pitch period of the input buffer.
    private int findPitchPeriod(short samples[], int position, boolean preferNewPeriod) {
        int period = findPitchPeriodInRange(samples, position, minPeriod, maxPeriod);

        if(quality != 0 && prevPeriod != 0) {
            if(prevPeriodBetter(prevMinDiff, period, preferNewPeriod)) {
                period = prevPeriod;
            }
        }
        return period;
    }

    // Interpolate the signal to shift the pitch.
    private void interpolate(short in[], int inPos, short out[], int outPos, int period, int oldSamples, int newSamples) {
        for(int i = 0; i < numChannels; i++) {
            for(int j = 0; j < newSamples; j++) {
                int offset = (int)((long)j*oldSamples/newSamples);
                short left = in[(inPos + offset)*numChannels + i];
                short right = in[(inPos + Math.min(offset + 1, oldSamples - 1))*numChannels + i];
                int position = (int)((long)j*oldSamples % newSamples);
                out[(outPos + j)*numChannels + i] = (short)((left*(newSamples - position) + right*position)/newSamples);
            }
        }
    }

    // Shift the pitch of the buffer.  This changes both the pitch and the rate.
    private void adjustPitch(int originalNumOutputSamples) {
        int period, newPeriod;
        int numSamples = numOutputSamples - originalNumOutputSamples;

        if(numPitchSamples + numSamples > pitchBufferSlots) {
            pitchBufferSlots += (pitchBufferSlots >> 1) + numSamples;
            pitchBuffer = resize(pitchBuffer, pitchBufferSlots);
        }
        System.arraycopy(outputBuffer, originalNumOutputSamples*numChannels, pitchBuffer, numPitchSamples*numChannels, numSamples*numChannels);
        numOutputSamples = originalNumOutputSamples;
        numPitchSamples += numSamples;
        int position = 0;
        while(position + (maxPeriod << 1) <= numPitchSamples) {
            period = findPitchPeriod(pitchBuffer, position, false);
            newPeriod = (int)(period/pitch);
            if(numOutputSamples + newPeriod > outputBufferSlots) {
                outputBufferSlots += (outputBufferSlots >> 1) + newPeriod;
                outputBuffer = resize(outputBuffer, outputBufferSlots);
            }
            if(pitch != 1.0f) {
                interpolate(pitchBuffer, position, outputBuffer, numOutputSamples, period, period, newPeriod);
            } else {
                System.arraycopy(pitchBuffer, position*numChannels, outputBuffer, numOutputSamples*numChannels, period*numChannels);
            }
            numOutputSamples += newPeriod;
            position += period;
        }
        numPitchSamples -= position;
        System.arraycopy(pitchBuffer, position*numChannels, pitchBuffer, 0, numPitchSamples*numChannels);
    }

    // Approximate an overlap-add.
    private void overlapAddWithPitch(int numSamples, int numChannels, short out[], int outPos, short rampDown[], int rampDownPos,
                short rampUp[], int rampUpPos) {
        for(int i = 0; i < numChannels; i++) {
            for(int j = 0; j < numSamples; j++) {
                short down = rampDown[(rampDownPos + j)*numChannels + i];
                short up = rampUp[(rampUpPos + j)*numChannels + i];
                out[(outPos + j)*numChannels + i] = (short)((down*(numSamples - j) + up*j)/numSamples);
            }
        }
    }

    // Change the rate of the buffer by interpolating.
    private void adjustRate(float rate, int originalNumOutputSamples) {
        if(this.rate == rate) {
            return;
        }
        int numSamples = numOutputSamples - originalNumOutputSamples;
        int newSamples = (int)(numSamples/rate);
        int position = 0;

        if(numPitchSamples + numSamples > pitchBufferSlots) {
            pitchBufferSlots += (pitchBufferSlots >> 1) + numSamples;
            pitchBuffer = resize(pitchBuffer, pitchBufferSlots);
        }
        if(numOutputSamples + newSamples > outputBufferSlots) {
            outputBufferSlots += (outputBufferSlots >> 1) + newSamples;
            outputBuffer = resize(outputBuffer, outputBufferSlots);
        }
        System.arraycopy(outputBuffer, originalNumOutputSamples*numChannels, pitchBuffer, numPitchSamples*numChannels, numSamples*numChannels);
        numOutputSamples = originalNumOutputSamples;
        int oldNumPitchSamples = numPitchSamples;
        numPitchSamples += newSamples;
        // This is a very simple linear interpolator.
        for(int i = 0; i < numChannels; i++) {
            for(int j = 0; j < newSamples; j++) {
                int offset = (int)((long)j*numSamples/newSamples);
                short left = pitchBuffer[(oldNumPitchSamples + offset)*numChannels + i];
                short right = pitchBuffer[(oldNumPitchSamples + Math.min(offset + 1, numSamples - 1))*numChannels + i];
                int pos = (int)((long)j*numSamples%newSamples);
                outputBuffer[(numOutputSamples + j)*numChannels + i] = (short)((left*(newSamples - pos) + right*pos)/newSamples);
            }
        }
        numOutputSamples += newSamples;
    }

    // Change the speed of the stream.
    private void skipInPitchBuffer(int numSamples) {
        int numRemainingSamples = numPitchSamples - numSamples;

        System.arraycopy(pitchBuffer, numSamples*numChannels, pitchBuffer, 0, numRemainingSamples*numChannels);
        numPitchSamples = numRemainingSamples;
    }

    // Change the speed of the stream.
    private void insertPitchBuffer(int numSamples, short samples[], int position) {
        if(numPitchSamples + numSamples > pitchBufferSlots) {
            pitchBufferSlots += (pitchBufferSlots >> 1) + numSamples;
            pitchBuffer = resize(pitchBuffer, pitchBufferSlots);
        }
        System.arraycopy(samples, position*numChannels, pitchBuffer, numPitchSamples*numChannels, numSamples*numChannels);
        numPitchSamples += numSamples;
    }

    // Change the speed of the stream.
    private void changeSpeed(float speed) {
        if(inputBufferFill < maxPeriod << 1) {
            return;
        }
        int numSamples = inputBufferFill;
        int position = 0;
        do {
            int period = findPitchPeriod(inputBuffer, position, true);
            int newPeriod = (int)(period/speed);
            if(numOutputSamples + newPeriod > outputBufferSlots) {
                outputBufferSlots += (outputBufferSlots >> 1) + newPeriod;
                outputBuffer = resize(outputBuffer, outputBufferSlots);
            }
            if(speed >= 1.0f) {
                overlapAdd(newPeriod, numChannels, outputBuffer, numOutputSamples, inputBuffer, position, inputBuffer, position + period - newPeriod);
                numOutputSamples += newPeriod;
                position += period;
            } else {
                int numInsertSamples = newPeriod - period;
                System.arraycopy(inputBuffer, position*numChannels, outputBuffer, numOutputSamples*numChannels, period*numChannels);
                numOutputSamples += period;
                overlapAdd(numInsertSamples, numChannels, outputBuffer, numOutputSamples, inputBuffer, position + period - numInsertSamples, inputBuffer, position);
                numOutputSamples += numInsertSamples;
                position += period;
            }
        } while(position + (maxPeriod << 1) <= numSamples);
        removeInputSamples(position);
    }

    // Change the speed and pitch of the stream.
    private void processStream() {
        int originalNumOutputSamples = numOutputSamples;
        float s = speed/pitch;
        float r = rate*pitch;

        if(s > 1.00001 || s < 0.99999) {
            changeSpeed(s);
        } else {
            copyInputSamplesToOutput(0, inputBufferFill);
            inputBufferFill = 0;
        }
        if(r != 1.0f) {
            adjustRate(r, originalNumOutputSamples);
        }
        if(pitch != 1.0f) {
            adjustPitch(originalNumOutputSamples);
        }
    }

    // Write floating point data to the input buffer.
    public void writeFloatToStream(float samples[], int numSamples) {
        if(inputBufferFill + numSamples > inputBufferSlots) {
            inputBufferSlots += (inputBufferSlots >> 1) + numSamples;
            inputBuffer = resize(inputBuffer, inputBufferSlots);
        }
        for(int i = 0; i < numSamples*numChannels; i++) {
            inputBuffer[inputBufferFill*numChannels + i] = (short)(samples[i]*32767.0f);
        }
        inputBufferFill += numSamples;
        processStream();
    }

    // Read floating point data from the output buffer.
    public int readFloatFromStream(float samples[], int maxSamples) {
        int numSamples = numOutputSamples < maxSamples? numOutputSamples : maxSamples;

        for(int i = 0; i < numSamples*numChannels; i++) {
            samples[i] = outputBuffer[i]/32767.0f;
        }
        int numRemainingSamples = numOutputSamples - numSamples;
        System.arraycopy(outputBuffer, numSamples*numChannels, outputBuffer, 0, numRemainingSamples*numChannels);
        numOutputSamples = numRemainingSamples;
        return numSamples;
    }

    // Write short data to the input buffer.
    public void writeShortToStream(short samples[], int numSamples) {
        if(inputBufferFill + numSamples > inputBufferSlots) {
            inputBufferSlots += (inputBufferSlots >> 1) + numSamples;
            inputBuffer = resize(inputBuffer, inputBufferSlots);
        }
        System.arraycopy(samples, 0, inputBuffer, inputBufferFill*numChannels, numSamples*numChannels);
        inputBufferFill += numSamples;
        processStream();
    }

    // Read short data from the output buffer.
    public int readShortFromStream(short samples[], int maxSamples) {
        int numSamples = numOutputSamples < maxSamples? numOutputSamples : maxSamples;

        System.arraycopy(outputBuffer, 0, samples, 0, numSamples*numChannels);
        int numRemainingSamples = numOutputSamples - numSamples;
        System.arraycopy(outputBuffer, numSamples*numChannels, outputBuffer, 0, numRemainingSamples*numChannels);
        numOutputSamples = numRemainingSamples;
        return numSamples;
    }

    // Flush the stream.
    public void flushStream() {
        int remainingSamples = inputBufferFill;
        int period = findPitchPeriod(inputBuffer, 0, false);
        int numSamples = (int)(remainingSamples/speed);
        if(numOutputSamples + numSamples > outputBufferSlots) {
            outputBufferSlots += (outputBufferSlots >> 1) + numSamples;
            outputBuffer = resize(outputBuffer, outputBufferSlots);
        }
        // This is a very simple linear interpolator for the end of the stream.
        for(int i = 0; i < numChannels; i++) {
            for(int j = 0; j < numSamples; j++) {
                short left = inputBuffer[(int)((long)j*remainingSamples/numSamples)*numChannels + i];
                short right = inputBuffer[(int)((long)j*remainingSamples/numSamples + 1)*numChannels + i];
                int pos = (int)((long)j*remainingSamples%numSamples);
                outputBuffer[(numOutputSamples + j)*numChannels + i] = (short)((left*(numSamples - pos) + right*pos)/numSamples);
            }
        }
        numOutputSamples += numSamples;
        inputBufferFill = 0;
    }

    // Get the number of samples available in the output buffer.
    public int samplesAvailable() {
        return numOutputSamples;
    }
}
