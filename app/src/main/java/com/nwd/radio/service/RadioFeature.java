package com.nwd.radio.service;

import android.os.IBinder;
import android.os.IInterface;
import android.os.Parcel;
import android.os.RemoteException;
import com.nwd.radio.service.data.Frequency;
import com.nwd.radio.service.data.RadioPoint;

public interface RadioFeature extends IInterface {
    void setCurrentFrequency(int freq, byte band, int index) throws RemoteException;
    Frequency getCurrentFrequency() throws RemoteException;
    void seek(boolean up) throws RemoteException;
    void search(boolean up) throws RemoteException;
    void changeBand() throws RemoteException;
    void AMS() throws RemoteException;
    void INTRO() throws RemoteException;
    void setNearOn(boolean on) throws RemoteException;
    boolean isNearOn() throws RemoteException;
    boolean isHasStrero() throws RemoteException;
    void setStreroOn(boolean on) throws RemoteException;
    boolean isStreroOn() throws RemoteException;
    void setRadioBackServiceOn(boolean on) throws RemoteException;
    boolean isRadioBackServiceOn() throws RemoteException;
    void saveCurrentFrequency(byte index) throws RemoteException;
    Frequency[] getPrefabFrequency() throws RemoteException;
    RadioPoint[] getRadioPoint() throws RemoteException;
    byte getRadioState() throws RemoteException;
    void registCallback(RadioCallback cb) throws RemoteException;
    void unRegistCallback(RadioCallback cb) throws RemoteException;
    void prefeb(boolean next) throws RemoteException;
    String getRtMessage() throws RemoteException;
    int getCurrentScanState() throws RemoteException;

    final class Stub {
        private static final String DESCRIPTOR = "com.nwd.radio.service.RadioFeature";

        public static RadioFeature asInterface(IBinder obj) {
            if (obj == null) return null;
            IInterface iin = obj.queryLocalInterface(DESCRIPTOR);
            if (iin instanceof RadioFeature) return (RadioFeature) iin;
            return new Proxy(obj);
        }

        private static class Proxy implements RadioFeature {
            private final IBinder mRemote;

            Proxy(IBinder remote) {
                mRemote = remote;
            }

            @Override
            public IBinder asBinder() { return mRemote; }

            @Override
            public void setCurrentFrequency(int freq, byte band, int index) throws RemoteException {
                Parcel d = Parcel.obtain(), r = Parcel.obtain();
                try {
                    d.writeInterfaceToken(DESCRIPTOR);
                    d.writeInt(freq);
                    d.writeByte(band);
                    d.writeInt(index);
                    mRemote.transact(1, d, r, 0);
                    r.readException();
                } finally { r.recycle(); d.recycle(); }
            }

            @Override
            public Frequency getCurrentFrequency() throws RemoteException {
                Parcel d = Parcel.obtain(), r = Parcel.obtain();
                try {
                    d.writeInterfaceToken(DESCRIPTOR);
                    mRemote.transact(2, d, r, 0);
                    r.readException();
                    return (r.readInt() != 0) ? Frequency.CREATOR.createFromParcel(r) : null;
                } finally { r.recycle(); d.recycle(); }
            }

            @Override
            public void seek(boolean up) throws RemoteException {
                Parcel d = Parcel.obtain(), r = Parcel.obtain();
                try {
                    d.writeInterfaceToken(DESCRIPTOR);
                    d.writeInt(up ? 1 : 0);
                    mRemote.transact(3, d, r, 0);
                    r.readException();
                } finally { r.recycle(); d.recycle(); }
            }

            @Override
            public void search(boolean up) throws RemoteException {
                Parcel d = Parcel.obtain(), r = Parcel.obtain();
                try {
                    d.writeInterfaceToken(DESCRIPTOR);
                    d.writeInt(up ? 1 : 0);
                    mRemote.transact(4, d, r, 0);
                    r.readException();
                } finally { r.recycle(); d.recycle(); }
            }

            @Override
            public void changeBand() throws RemoteException {
                Parcel d = Parcel.obtain(), r = Parcel.obtain();
                try {
                    d.writeInterfaceToken(DESCRIPTOR);
                    mRemote.transact(5, d, r, 0);
                    r.readException();
                } finally { r.recycle(); d.recycle(); }
            }

            @Override
            public void AMS() throws RemoteException {
                Parcel d = Parcel.obtain(), r = Parcel.obtain();
                try {
                    d.writeInterfaceToken(DESCRIPTOR);
                    mRemote.transact(6, d, r, 0);
                    r.readException();
                } finally { r.recycle(); d.recycle(); }
            }

            @Override
            public void INTRO() throws RemoteException {
                Parcel d = Parcel.obtain(), r = Parcel.obtain();
                try {
                    d.writeInterfaceToken(DESCRIPTOR);
                    mRemote.transact(7, d, r, 0);
                    r.readException();
                } finally { r.recycle(); d.recycle(); }
            }

            @Override
            public void setNearOn(boolean on) throws RemoteException {
                Parcel d = Parcel.obtain(), r = Parcel.obtain();
                try {
                    d.writeInterfaceToken(DESCRIPTOR);
                    d.writeInt(on ? 1 : 0);
                    mRemote.transact(8, d, r, 0);
                    r.readException();
                } finally { r.recycle(); d.recycle(); }
            }

            @Override
            public boolean isNearOn() throws RemoteException {
                Parcel d = Parcel.obtain(), r = Parcel.obtain();
                try {
                    d.writeInterfaceToken(DESCRIPTOR);
                    mRemote.transact(9, d, r, 0);
                    r.readException();
                    return r.readInt() != 0;
                } finally { r.recycle(); d.recycle(); }
            }

            @Override
            public boolean isHasStrero() throws RemoteException {
                Parcel d = Parcel.obtain(), r = Parcel.obtain();
                try {
                    d.writeInterfaceToken(DESCRIPTOR);
                    mRemote.transact(10, d, r, 0);
                    r.readException();
                    return r.readInt() != 0;
                } finally { r.recycle(); d.recycle(); }
            }

            @Override
            public void setStreroOn(boolean on) throws RemoteException {
                Parcel d = Parcel.obtain(), r = Parcel.obtain();
                try {
                    d.writeInterfaceToken(DESCRIPTOR);
                    d.writeInt(on ? 1 : 0);
                    mRemote.transact(11, d, r, 0);
                    r.readException();
                } finally { r.recycle(); d.recycle(); }
            }

            @Override
            public boolean isStreroOn() throws RemoteException {
                Parcel d = Parcel.obtain(), r = Parcel.obtain();
                try {
                    d.writeInterfaceToken(DESCRIPTOR);
                    mRemote.transact(12, d, r, 0);
                    r.readException();
                    return r.readInt() != 0;
                } finally { r.recycle(); d.recycle(); }
            }

            @Override
            public void setRadioBackServiceOn(boolean on) throws RemoteException {
                Parcel d = Parcel.obtain(), r = Parcel.obtain();
                try {
                    d.writeInterfaceToken(DESCRIPTOR);
                    d.writeInt(on ? 1 : 0);
                    mRemote.transact(13, d, r, 0);
                    r.readException();
                } finally { r.recycle(); d.recycle(); }
            }

            @Override
            public boolean isRadioBackServiceOn() throws RemoteException {
                Parcel d = Parcel.obtain(), r = Parcel.obtain();
                try {
                    d.writeInterfaceToken(DESCRIPTOR);
                    mRemote.transact(14, d, r, 0);
                    r.readException();
                    return r.readInt() != 0;
                } finally { r.recycle(); d.recycle(); }
            }

            @Override
            public void saveCurrentFrequency(byte index) throws RemoteException {
                Parcel d = Parcel.obtain(), r = Parcel.obtain();
                try {
                    d.writeInterfaceToken(DESCRIPTOR);
                    d.writeByte(index);
                    mRemote.transact(20, d, r, 0);
                    r.readException();
                } finally { r.recycle(); d.recycle(); }
            }

            @Override
            public Frequency[] getPrefabFrequency() throws RemoteException {
                Parcel d = Parcel.obtain(), r = Parcel.obtain();
                try {
                    d.writeInterfaceToken(DESCRIPTOR);
                    mRemote.transact(21, d, r, 0);
                    r.readException();
                    return r.createTypedArray(Frequency.CREATOR);
                } finally { r.recycle(); d.recycle(); }
            }

            @Override
            public RadioPoint[] getRadioPoint() throws RemoteException {
                Parcel d = Parcel.obtain(), r = Parcel.obtain();
                try {
                    d.writeInterfaceToken(DESCRIPTOR);
                    mRemote.transact(22, d, r, 0);
                    r.readException();
                    return r.createTypedArray(RadioPoint.CREATOR);
                } finally { r.recycle(); d.recycle(); }
            }

            @Override
            public byte getRadioState() throws RemoteException {
                Parcel d = Parcel.obtain(), r = Parcel.obtain();
                try {
                    d.writeInterfaceToken(DESCRIPTOR);
                    mRemote.transact(23, d, r, 0);
                    r.readException();
                    return r.readByte();
                } finally { r.recycle(); d.recycle(); }
            }

            @Override
            public void registCallback(RadioCallback cb) throws RemoteException {
                Parcel d = Parcel.obtain(), r = Parcel.obtain();
                try {
                    d.writeInterfaceToken(DESCRIPTOR);
                    d.writeStrongBinder(cb != null ? cb.asBinder() : null);
                    mRemote.transact(24, d, r, 0);
                    r.readException();
                } finally { r.recycle(); d.recycle(); }
            }

            @Override
            public void unRegistCallback(RadioCallback cb) throws RemoteException {
                Parcel d = Parcel.obtain(), r = Parcel.obtain();
                try {
                    d.writeInterfaceToken(DESCRIPTOR);
                    d.writeStrongBinder(cb != null ? cb.asBinder() : null);
                    mRemote.transact(25, d, r, 0);
                    r.readException();
                } finally { r.recycle(); d.recycle(); }
            }

            @Override
            public void prefeb(boolean next) throws RemoteException {
                Parcel d = Parcel.obtain(), r = Parcel.obtain();
                try {
                    d.writeInterfaceToken(DESCRIPTOR);
                    d.writeInt(next ? 1 : 0);
                    mRemote.transact(26, d, r, 0);
                    r.readException();
                } finally { r.recycle(); d.recycle(); }
            }

            @Override
            public String getRtMessage() throws RemoteException {
                Parcel d = Parcel.obtain(), r = Parcel.obtain();
                try {
                    d.writeInterfaceToken(DESCRIPTOR);
                    mRemote.transact(28, d, r, 0);
                    r.readException();
                    return r.readString();
                } finally { r.recycle(); d.recycle(); }
            }

            @Override
            public int getCurrentScanState() throws RemoteException {
                Parcel d = Parcel.obtain(), r = Parcel.obtain();
                try {
                    d.writeInterfaceToken(DESCRIPTOR);
                    mRemote.transact(30, d, r, 0);
                    r.readException();
                    return r.readInt();
                } finally { r.recycle(); d.recycle(); }
            }
        }
    }
}
