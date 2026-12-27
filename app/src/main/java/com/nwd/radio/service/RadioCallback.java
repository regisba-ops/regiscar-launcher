package com.nwd.radio.service;

import android.os.Binder;
import android.os.IBinder;
import android.os.IInterface;
import android.os.Parcel;
import android.os.RemoteException;
import com.nwd.radio.service.data.Frequency;
import com.nwd.radio.service.data.RadioPoint;

public interface RadioCallback extends IInterface {
    void notifyState(byte state) throws RemoteException;
    void notifyCurrentFrequency(byte band, int freq, String psName, int index) throws RemoteException;
    void notifyNearOn(boolean on) throws RemoteException;
    void notifyStereo(boolean hasStereo) throws RemoteException;
    void notifyStereoOn(boolean on) throws RemoteException;
    void notifyRDSStateChange() throws RemoteException;
    void notifyCurrentPTYType(byte pty) throws RemoteException;
    void notifyPrefabFrequency(Frequency[] freqs) throws RemoteException;
    void notifyPrefabPTYType(byte pty) throws RemoteException;
    void notifyRadioPoint(RadioPoint[] points) throws RemoteException;
    void notifyCurrentIsTA(boolean isTa) throws RemoteException;
    void notifyRdsShowState(boolean show) throws RemoteException;
    void notifyRtMessage(String rt) throws RemoteException;
    void notifyRadioScanState(int state) throws RemoteException;

    abstract class Stub extends Binder implements RadioCallback {
        private static final String DESCRIPTOR = "com.nwd.radio.service.RadioCallback";
        static final int TRANSACTION_notifyState = 1;
        static final int TRANSACTION_notifyCurrentFrequency = 2;
        static final int TRANSACTION_notifyNearOn = 3;
        static final int TRANSACTION_notifyStereo = 4;
        static final int TRANSACTION_notifyStereoOn = 5;
        static final int TRANSACTION_notifyRDSStateChange = 6;
        static final int TRANSACTION_notifyCurrentPTYType = 7;
        static final int TRANSACTION_notifyPrefabFrequency = 8;
        static final int TRANSACTION_notifyPrefabPTYType = 9;
        static final int TRANSACTION_notifyRadioPoint = 10;
        static final int TRANSACTION_notifyCurrentIsTA = 11;
        static final int TRANSACTION_notifyRdsShowState = 12;
        static final int TRANSACTION_notifyRtMessage = 13;
        static final int TRANSACTION_notifyRadioScanState = 14;

        public Stub() {
            attachInterface(this, DESCRIPTOR);
        }

        @Override
        public IBinder asBinder() {
            return this;
        }

        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            switch (code) {
                case INTERFACE_TRANSACTION:
                    reply.writeString(DESCRIPTOR);
                    return true;
                case TRANSACTION_notifyState:
                    data.enforceInterface(DESCRIPTOR);
                    notifyState(data.readByte());
                    reply.writeNoException();
                    return true;
                case TRANSACTION_notifyCurrentFrequency:
                    data.enforceInterface(DESCRIPTOR);
                    byte band = data.readByte();
                    int freq = data.readInt();
                    String ps = data.readString();
                    int idx = data.readInt();
                    notifyCurrentFrequency(band, freq, ps, idx);
                    reply.writeNoException();
                    return true;
                case TRANSACTION_notifyNearOn:
                    data.enforceInterface(DESCRIPTOR);
                    notifyNearOn(data.readInt() != 0);
                    reply.writeNoException();
                    return true;
                case TRANSACTION_notifyStereo:
                    data.enforceInterface(DESCRIPTOR);
                    notifyStereo(data.readInt() != 0);
                    reply.writeNoException();
                    return true;
                case TRANSACTION_notifyStereoOn:
                    data.enforceInterface(DESCRIPTOR);
                    notifyStereoOn(data.readInt() != 0);
                    reply.writeNoException();
                    return true;
                case TRANSACTION_notifyRDSStateChange:
                    data.enforceInterface(DESCRIPTOR);
                    notifyRDSStateChange();
                    reply.writeNoException();
                    return true;
                case TRANSACTION_notifyCurrentPTYType:
                    data.enforceInterface(DESCRIPTOR);
                    notifyCurrentPTYType(data.readByte());
                    reply.writeNoException();
                    return true;
                case TRANSACTION_notifyPrefabFrequency:
                    data.enforceInterface(DESCRIPTOR);
                    Frequency[] freqs = data.createTypedArray(Frequency.CREATOR);
                    notifyPrefabFrequency(freqs);
                    reply.writeNoException();
                    return true;
                case TRANSACTION_notifyPrefabPTYType:
                    data.enforceInterface(DESCRIPTOR);
                    notifyPrefabPTYType(data.readByte());
                    reply.writeNoException();
                    return true;
                case TRANSACTION_notifyRadioPoint:
                    data.enforceInterface(DESCRIPTOR);
                    RadioPoint[] pts = data.createTypedArray(RadioPoint.CREATOR);
                    notifyRadioPoint(pts);
                    reply.writeNoException();
                    return true;
                case TRANSACTION_notifyCurrentIsTA:
                    data.enforceInterface(DESCRIPTOR);
                    notifyCurrentIsTA(data.readInt() != 0);
                    reply.writeNoException();
                    return true;
                case TRANSACTION_notifyRdsShowState:
                    data.enforceInterface(DESCRIPTOR);
                    notifyRdsShowState(data.readInt() != 0);
                    reply.writeNoException();
                    return true;
                case TRANSACTION_notifyRtMessage:
                    data.enforceInterface(DESCRIPTOR);
                    notifyRtMessage(data.readString());
                    reply.writeNoException();
                    return true;
                case TRANSACTION_notifyRadioScanState:
                    data.enforceInterface(DESCRIPTOR);
                    notifyRadioScanState(data.readInt());
                    reply.writeNoException();
                    return true;
            }
            return super.onTransact(code, data, reply, flags);
        }
    }
}
