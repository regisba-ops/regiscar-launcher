package com.nwd.radio.service.data;

import android.os.Parcel;
import android.os.Parcelable;

public class RadioPoint implements Parcelable {
    private int mFrequencyMin;
    private int mFrequencyMax;
    private int mFrequencyStep;

    public RadioPoint() {
    }

    public RadioPoint(int min, int max, int step) {
        this.mFrequencyMin = min;
        this.mFrequencyMax = max;
        this.mFrequencyStep = step;
    }

    private RadioPoint(Parcel in) {
        this.mFrequencyMin = in.readInt();
        this.mFrequencyMax = in.readInt();
        this.mFrequencyStep = in.readInt();
    }

    public int getFrequencyMin() { return mFrequencyMin; }
    public int getFrequencyMax() { return mFrequencyMax; }
    public int getFrequencyStep() { return mFrequencyStep; }

    @Override
    public int describeContents() { return 0; }

    @Override
    public void writeToParcel(Parcel dest, int flags) {
        dest.writeInt(mFrequencyMin);
        dest.writeInt(mFrequencyMax);
        dest.writeInt(mFrequencyStep);
    }

    public static final Creator<RadioPoint> CREATOR = new Creator<RadioPoint>() {
        @Override
        public RadioPoint createFromParcel(Parcel in) {
            return new RadioPoint(in);
        }

        @Override
        public RadioPoint[] newArray(int size) {
            return new RadioPoint[size];
        }
    };
}
