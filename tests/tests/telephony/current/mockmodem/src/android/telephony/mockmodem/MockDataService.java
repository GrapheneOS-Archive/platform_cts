/*
 * Copyright (C) 2022 The Android Open Source Project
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

package android.telephony.mockmodem;

import static android.hardware.radio.data.SetupDataCallResult.DATA_CONNECTION_STATUS_INACTIVE;

import android.content.Context;
import android.hardware.radio.RadioError;
import android.hardware.radio.data.DataCallFailCause;
import android.hardware.radio.data.DataProfileInfo;
import android.hardware.radio.data.LinkAddress;
import android.hardware.radio.data.PdpProtocolType;
import android.hardware.radio.data.Qos;
import android.hardware.radio.data.QosSession;
import android.hardware.radio.data.SetupDataCallResult;
import android.hardware.radio.data.SliceInfo;
import android.hardware.radio.data.TrafficDescriptor;
import android.net.LinkProperties;
import android.net.NetworkCapabilities;
import android.net.RouteInfo;
import android.util.Log;

import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MockDataService {
    private static final String TAG = "MockDataService";
    private static final Pattern PROTOCOL_TYPE_PATTERN =
            Pattern.compile("\\bprotocolType=(-?\\d+)");
    private String mTag;
    private Context mContext;

    // Data Profile
    List<DataProfileInfo> mDataProfileInfo = new ArrayList<>();
    DataProfileInfo mInitialAttachProfile;
    int mInitialAttachProfileId;

    // setup data call
    public static final int APN_TYPE_IMS = 0;
    public static final int APN_TYPE_DEFAULT = 1;
    public static final int PHONE0 = 0;
    public static final int PHONE1 = 1;

    SetupDataCallResult mSetupDataCallResultIms = new SetupDataCallResult();
    SetupDataCallResult mSetupDataCallResultDefault = new SetupDataCallResult();

    // data call list
    static List<SetupDataCallResult> sDataCallLists = new ArrayList<>();

    // Supported capability in physical layer
    static List<String> sSupportedCapabilities = new ArrayList<>();

    /* Mock Data Config XML TAG definition */
    private static final String MOCK_DATA_CONFIG_TAG = "MockDataConfig";
    private static final String MOCK_CUTTLEFISH_CONFIG_TAG = "CuttlefishConfig";
    private static final String MOCK_CUTTLEFISH_TYPE = "Cuttlefish";
    private static final String MOCK_INTERFACE_NAME_TAG = "InterfaceName";
    private static final String MOCK_IP_ADDRESS_TAG = "IpAddress";
    private static final String MOCK_DNS_ADDRESS_TAG = "DnsAddress";
    private static final String MOCK_GATEWAY_ADDRESS_TAG = "GatewayAddress";
    private static final String MOCK_MTU_V4_TAG = "MtuV4";

    // Setup data call result parameteres
    int mDataCallFailCause;
    int mSuggestedRetryTime;
    int mImsCid;
    int mImsType;
    String mImsIfname;
    String mImsAddress;
    String[] mImsGateways;
    String[] mImsPcscf;
    int mImsMtuV4;
    int mImsMtuV6;
    int mInternetCid;
    int mInternetType;
    String mInternetIfname;
    String mInternetAddress;
    String[] mInternetDnses;
    String[] mInternetGateways;
    int mInternetMtuV4;
    int mInternetMtuV6;
    int mAddressProperties;
    long mLaDeprecationTime;
    long mLaExpirationTime;
    Qos mDefaultQos;
    QosSession[] mQosSessions;
    byte mHandoverFailureMode;
    int mPduSessionId;
    SliceInfo mSliceInfo;
    TrafficDescriptor[] mTrafficDescriptors;
    private final Object mDataCallListLock = new Object();
    LinkAddress[] mImsLinkAddress;
    LinkAddress[] mDefaultLinkAddress;
    int mPhoneId;

    private boolean mIsUserDataEnabled;
    private boolean mIsUserDataRoamingEnabled;
    private boolean mIsImsDataNetworkNotified;

    public MockDataService(Context context, int instanceId) {
        mTag = TAG + "-" + instanceId;
        mContext = context;
        mPhoneId = instanceId;
        initializeParameter();
    }

    /* Default value definition */
    private void initializeParameter() {
        this.mDataCallFailCause = DataCallFailCause.NONE;
        this.mSuggestedRetryTime = -1;

        this.mImsType = PdpProtocolType.IP;
        this.mImsIfname = "mock_network0";
        this.mImsAddress = "192.168.66.2";
        this.mImsGateways = new String[] {"0.0.0.0"};
        this.mImsPcscf = new String[] {"192.168.66.100", "192.168.66.101"};
        this.mImsMtuV4 = 1280;
        this.mImsMtuV6 = 0;
        this.mImsLinkAddress = new LinkAddress[1];

        this.mInternetType = PdpProtocolType.IP;
        this.mInternetIfname = "mock_network1";
        this.mInternetAddress = "192.168.66.1";
        this.mInternetDnses = new String[] {"8.8.8.8"};
        this.mInternetGateways = new String[] {"0.0.0.0"};
        this.mInternetMtuV4 = 1280;
        this.mInternetMtuV6 = 0;
        this.mDefaultLinkAddress = new LinkAddress[1];

        this.mAddressProperties = LinkAddress.ADDRESS_PROPERTY_NONE;
        this.mLaDeprecationTime = 0x7FFFFFFF;
        this.mLaExpirationTime = 0x7FFFFFFF;

        this.mDefaultQos = new Qos();
        this.mQosSessions = new QosSession[0];
        this.mHandoverFailureMode =
                SetupDataCallResult.HANDOVER_FAILURE_MODE_NO_FALLBACK_RETRY_HANDOVER;
        this.mPduSessionId = 0;
        this.mSliceInfo = null;
        this.mTrafficDescriptors = new TrafficDescriptor[0];
        resetCapability();
    }

    public int setDataProfileInfo(DataProfileInfo[] dataProfilesInfo) {
        int result = RadioError.NONE;
        if (dataProfilesInfo != null) {
            mDataProfileInfo.clear();
            for (DataProfileInfo dp : dataProfilesInfo) {
                mDataProfileInfo.add(dp);
                Log.d(mTag, "setDataProfileInfo: profileId=" + dp.profileId + ", " + dp.apn);
            }
            return result;
        }
        return RadioError.INVALID_ARGUMENTS;
    }

    public int setInitialAttachProfile(DataProfileInfo dataProfileInfo) {
        int result = RadioError.NONE;
        if (dataProfileInfo != null) {
            Log.d(mTag, "setInitialAttachProfile: profileId=" + dataProfileInfo.profileId);
            mInitialAttachProfile = dataProfileInfo;
            mInitialAttachProfileId = dataProfileInfo.profileId;
            return result;
        }
        return RadioError.INVALID_ARGUMENTS;
    }

    SetupDataCallResult setupDataCall(int apnType) {
        checkExistDataCall(apnType);

        SetupDataCallResult dc = new SetupDataCallResult();
        dc.cause = this.mDataCallFailCause;
        dc.suggestedRetryTime = this.mSuggestedRetryTime;

        dc.active = SetupDataCallResult.DATA_CONNECTION_STATUS_ACTIVE;
        LinkAddress[] arrayLinkAddress = new LinkAddress[1];
        LinkAddress linkAddress = new LinkAddress();

        switch (apnType) {
            case APN_TYPE_IMS:
                dc.cid = this.mImsCid;
                dc.type = this.mImsType;
                dc.ifname = this.mImsIfname;
                linkAddress.address = this.mImsAddress;
                linkAddress.addressProperties = this.mAddressProperties;
                linkAddress.deprecationTime = this.mLaDeprecationTime;
                linkAddress.expirationTime = this.mLaExpirationTime;
                arrayLinkAddress[0] = linkAddress;
                dc.addresses =
                        (this.mImsLinkAddress != null && this.mImsLinkAddress[0] != null)
                                ? this.mImsLinkAddress
                                : arrayLinkAddress;
                dc.gateways = this.mImsGateways;
                dc.pcscf = this.mImsPcscf;
                dc.mtuV4 = this.mImsMtuV4;
                dc.mtuV6 = this.mImsMtuV6;
                break;
            case APN_TYPE_DEFAULT:
                dc.cid = this.mInternetCid;
                dc.type = this.mInternetType;
                dc.ifname = this.mInternetIfname;
                linkAddress.address = this.mInternetAddress;
                linkAddress.addressProperties = this.mAddressProperties;
                linkAddress.deprecationTime = this.mLaDeprecationTime;
                linkAddress.expirationTime = this.mLaExpirationTime;
                arrayLinkAddress[0] = linkAddress;
                dc.addresses =
                        (this.mDefaultLinkAddress != null && this.mDefaultLinkAddress[0] != null)
                                ? this.mDefaultLinkAddress
                                : arrayLinkAddress;
                dc.dnses = this.mInternetDnses;
                dc.gateways = this.mInternetGateways;
                dc.mtuV4 = this.mInternetMtuV4;
                dc.mtuV6 = this.mInternetMtuV6;
                break;
            default:
                Log.d(mTag, "Unexpected APN type: " + apnType);
                return new SetupDataCallResult();
        }
        dc.defaultQos = this.mDefaultQos;
        dc.qosSessions = this.mQosSessions;
        dc.handoverFailureMode = this.mHandoverFailureMode;
        dc.pduSessionId = this.mPduSessionId;
        dc.sliceInfo = this.mSliceInfo;
        dc.trafficDescriptors = this.mTrafficDescriptors;
        synchronized (mDataCallListLock) {
            sDataCallLists.add(dc);
        }
        return dc;
    }

    /**
     * Get current data call list
     *
     * @return The SetupDataCallResult array list.
     */
    List<SetupDataCallResult> getDataCallList() {
        List<SetupDataCallResult> dataCallLists;
        synchronized (mDataCallListLock) {
            dataCallLists = sDataCallLists;
        }
        return dataCallLists;
    }

    void deactivateDataCall(int cid, int reason) {
        synchronized (mDataCallListLock) {
            Iterator<SetupDataCallResult> it = sDataCallLists.iterator();
            while (it.hasNext()) {
                SetupDataCallResult dc = it.next();
                if (dc.cid == cid) {
                    it.remove();
                }
            }
        }
    }

    void checkExistDataCall(int apnType) {
        synchronized (mDataCallListLock) {
            int cid = (apnType == APN_TYPE_IMS) ? mImsCid : mInternetCid;
            Iterator<SetupDataCallResult> it = sDataCallLists.iterator();
            while (it.hasNext()) {
                SetupDataCallResult dc = it.next();
                if (dc.cid == cid) {
                    it.remove();
                }
            }
        }
    }

    private int convertToMtuV4(String mtuv4) {
        int value = 0;
        try {
            value = Integer.parseInt(mtuv4);
        } catch (NumberFormatException ex) {
            Log.e(mTag, "Exception error: " + ex);
        }
        return value;
    }

    private String getInterfaceName(String string) {
        String interfaceName = "";
        try {
            interfaceName = string.split("InterfaceName: ")[1].split(" LinkAddresses")[0];
            Log.d(mTag, "getInterfaceName: " + interfaceName);
        } catch (Exception e) {
            Log.e(mTag, "Exception error: " + e);
        }
        return interfaceName;
    }

    private LinkAddress[] getIpAddress(String string) {
        String[] ipaddress = new String[] {};
        LinkAddress[] arrayLinkAddress = new LinkAddress[0];
        try {
            ipaddress =
                    string.split("LinkAddresses: \\[ ")[1].split(" ] DnsAddresses")[0].split(",");
            arrayLinkAddress = new LinkAddress[ipaddress.length];
            for (int idx = 0; idx < ipaddress.length; idx++) {
                if (ipaddress[idx].equals("LinkAddresses: [ ]")) {
                    throw new Exception("Not valid ip address");
                }
                LinkAddress linkAddress = new LinkAddress();
                linkAddress.address = ipaddress[idx];
                linkAddress.addressProperties = this.mAddressProperties;
                linkAddress.deprecationTime = this.mLaDeprecationTime;
                linkAddress.expirationTime = this.mLaExpirationTime;
                arrayLinkAddress[idx] = linkAddress;
                Log.d(mTag, "getIpAddress:" + linkAddress.address);
            }
        } catch (Exception e) {
            Log.e(mTag, "Exception error: " + e);
        }
        return arrayLinkAddress;
    }

    private String[] getDnses(String string) {
        String[] dnses = new String[] {};
        try {
            dnses =
                    string.split("DnsAddresses: \\[ ")[1]
                            .split(" ] Domains:")[0]
                            .replace("/", "")
                            .split(",");
            Log.d(mTag, "getDnses: " + Arrays.toString(dnses));
        } catch (Exception e) {
            Log.e(mTag, "Exception error: " + e);
        }
        return dnses;
    }

    private String[] getGateways(String string) {
        ArrayList<String> gateways = new ArrayList<String>();
        try {
            gateways.add(string.split("Routes: \\[ ")[1].split("-> ")[1].split(" ")[0]);
            Log.d(mTag, "getGateways: " + gateways);
        } catch (Exception e) {
            Log.e(mTag, "Exception error: " + e);
        }
        return gateways.toArray(new String[gateways.size()]);
    }

    private int getMtu(String string) {
        String mtu = "";
        try {
            mtu = string.split(" MTU: ")[1].split(" TcpBufferSizes:")[0];
            Log.d(mTag, "getMtu: " + mtu);
        } catch (Exception e) {
            Log.e(mTag, "Exception error: " + e);
        }
        return Integer.valueOf(mtu);
    }

    private String[] getPcscf(String string) {
        String[] pcscf = new String[] {};
        try {
            pcscf =
                    string.split(" PcscfAddresses: \\[ ")[1]
                            .split(" ] Domains:")[0]
                            .replace("/", "")
                            .split(",");
            Log.d(mTag, "getPcscf: " + Arrays.toString(pcscf));
        } catch (Exception e) {
            Log.e(mTag, "Exception error: " + e);
        }
        return pcscf;
    }

    private String getCapabilities(String string) {
        String capabilities = "";
        try {
            capabilities = string.trim().split("Capabilities:")[1].split("LinkUpBandwidth")[0];
            Log.d(mTag, "getCapabilities: " + capabilities);
        } catch (Exception e) {
            Log.e(mTag, "getCapabilities(): Exception error: " + e);
        }
        return capabilities;
    }

    private int getCid(String string) {
        int cid = 0;
        try {
            String strCid = string.split("WWAN cid=")[1].split("WLAN cid")[0].trim();
            cid = Integer.parseInt(strCid);
            Log.d(mTag, "getCid: " + strCid);
        } catch (Exception e) {
            Log.e(mTag, "getCid(): Exception error: " + e);
        }
        return cid;
    }

    public boolean isUserDataEnabled() {
        return mIsUserDataEnabled;
    }

    public boolean isUserDataRoamingEnabled() {
        return mIsUserDataRoamingEnabled;
    }

    public boolean isImsDataNetworkNotified() {
        return mIsImsDataNetworkNotified;
    }

    private int getProtocolType(String string) {
        Matcher matcher = PROTOCOL_TYPE_PATTERN.matcher(string);
        if (matcher.find()) {
            try {
                int protocolType = Integer.parseInt(matcher.group(1));
                Log.d(mTag, "getProtocolType: " + protocolType);
                return protocolType;
            } catch (NumberFormatException e) {
                Log.e(mTag, "getProtocolType(): Failed to parse protocol type", e);
            }
        }
        return PdpProtocolType.IP;
    }

    /**
     * Set bridge the data connection.
     *
     * @param cid The connection ID
     * @param lp The link properties
     * @param nc The network capabilities
     * @param apnType The APN type
     */
    public synchronized void setBridgeTheDataConnection(
            int cid, LinkProperties lp, NetworkCapabilities nc, int apnType) {
        try {
            Log.d(mTag, "setBridgeTheDataConnection: cid=" + cid + ", apnType=" + apnType);
            String ifname = lp.getInterfaceName();
            if (ifname == null) ifname = "";

            // Convert addresses
            List<android.net.LinkAddress> netAddresses = lp.getLinkAddresses();
            LinkAddress[] halAddresses = new LinkAddress[netAddresses.size()];
            for (int i = 0; i < netAddresses.size(); i++) {
                android.net.LinkAddress netAddr = netAddresses.get(i);
                LinkAddress halAddr = new LinkAddress();
                halAddr.address = netAddr.toString();
                halAddr.addressProperties = this.mAddressProperties;
                halAddr.deprecationTime = this.mLaDeprecationTime;
                halAddr.expirationTime = this.mLaExpirationTime;
                halAddresses[i] = halAddr;
            }

            // Convert DNS
            List<InetAddress> dnsServers = lp.getDnsServers();
            String[] dnses = new String[dnsServers.size()];
            for (int i = 0; i < dnsServers.size(); i++) {
                dnses[i] = dnsServers.get(i).getHostAddress();
            }

            // Convert Gateways
            List<RouteInfo> routes = lp.getRoutes();
            List<String> gateways = new ArrayList<>();
            for (RouteInfo route : routes) {
                if (route.getGateway() != null && (route.hasGateway() || route.isDefaultRoute())) {
                    gateways.add(route.getGateway().getHostAddress());
                }
            }
            String[] gatewayArray = gateways.toArray(new String[0]);

            // Convert PCSCF
            List<InetAddress> pcscfServers = lp.getPcscfServers();
            String[] pcscf = new String[pcscfServers.size()];
            for (int i = 0; i < pcscfServers.size(); i++) {
                pcscf[i] = pcscfServers.get(i).getHostAddress();
            }

            int mtu = lp.getMtu();

            // Determine protocol type
            int protocolType = PdpProtocolType.IP;
            boolean hasV4 = false;
            boolean hasV6 = false;
            for (android.net.LinkAddress addr : netAddresses) {
                if (addr.getAddress() instanceof java.net.Inet4Address) {
                    hasV4 = true;
                } else if (addr.getAddress() instanceof java.net.Inet6Address) {
                    hasV6 = true;
                }
            }
            if (hasV4 && hasV6) {
                protocolType = PdpProtocolType.IPV4V6;
            } else if (hasV6) {
                protocolType = PdpProtocolType.IPV6;
            }

            if (apnType == APN_TYPE_IMS) {
                if (!sSupportedCapabilities.contains("ims")) {
                    sSupportedCapabilities.add("ims");
                }
                this.mImsCid = cid;
                this.mImsIfname = ifname;
                this.mImsLinkAddress = halAddresses;
                this.mImsGateways = gatewayArray;
                this.mImsPcscf = pcscf;
                this.mImsMtuV4 = mtu;
                this.mImsMtuV6 = mtu;
                this.mImsType = protocolType;
            } else if (apnType == APN_TYPE_DEFAULT) {
                if (!sSupportedCapabilities.contains("internet")) {
                    sSupportedCapabilities.add("internet");
                }
                this.mInternetCid = cid;
                this.mInternetIfname = ifname;
                this.mDefaultLinkAddress = halAddresses;
                this.mInternetDnses = dnses;
                this.mInternetGateways = gatewayArray;
                this.mInternetMtuV4 = mtu;
                this.mInternetMtuV6 = mtu;
                this.mInternetType = protocolType;
            }
        } catch (Exception e) {
            Log.e(mTag, "Exception error in setBridgeTheDataConnection: " + e);
        }
    }

    /**
     * Sets all PDNs in the data call list as INACTIVE. Used to simulate explicit disconnect HAL
     * behaviour for all active connections.
     */
    public synchronized void deactivateAllDataCalls() {
        synchronized (mDataCallListLock) {
            for (SetupDataCallResult dc : sDataCallLists) {
                dc.active = DATA_CONNECTION_STATUS_INACTIVE;
            }
            Log.d(
                    mTag,
                    "deactivateAllDataCalls: Marked all calls as INACTIVE. Count="
                            + sDataCallLists.size());
        }
    }

    /** Reset the supported capabilities. */
    public synchronized void resetCapability() {
        sSupportedCapabilities = new ArrayList<>();
    }

    public synchronized boolean isSupportedCapability(String capability) {
        if (capability == null || capability.isEmpty()) return false;
        for (String cap : sSupportedCapabilities) {
            Log.d(mTag, "Supported Capability:" + cap + ", Requested Capability:" + capability);
            if (cap.contains(capability)) {
                return true;
            }
        }
        return false;
    }

    public synchronized void setDataCallFailCause(int failcause) {
        this.mDataCallFailCause = failcause;
    }

    public synchronized void setSuggestedRetryTime(int retrytime) {
        this.mSuggestedRetryTime = retrytime;
    }

    public synchronized void setImsMtuV4(int mtusize) {
        this.mImsMtuV4 = mtusize;
    }

    public synchronized void setImsMtuV6(int mtusize) {
        this.mImsMtuV6 = mtusize;
    }

    public synchronized void setInternetMtuV4(int mtusize) {
        this.mInternetMtuV4 = mtusize;
    }

    public synchronized void setInternetMtuV6(int mtusize) {
        this.mInternetMtuV6 = mtusize;
    }

    public synchronized void setUserDataEnabled(boolean isUserDataEnabled) {
        this.mIsUserDataEnabled = isUserDataEnabled;
    }

    public synchronized void setUserDataRoamingEnabled(boolean isUserDataRoamingEnabled) {
        this.mIsUserDataRoamingEnabled = isUserDataRoamingEnabled;
    }

    public synchronized void setImsDataNetworkNotified(boolean isImsDataNetworkNotified) {
        this.mIsImsDataNetworkNotified = isImsDataNetworkNotified;
    }

    /**
     * Sets the PDN with the particular cid as INACTIVE. Used to simulate explicit disconnect HAL
     * behaviour.
     *
     * @param cid The cid for the PDN to be set INACTIVE
     */
    public synchronized void setCallInactive(int cid) {
        synchronized (mDataCallListLock) {
            for (SetupDataCallResult dc : sDataCallLists) {
                if (dc.cid == cid) {
                    dc.active = DATA_CONNECTION_STATUS_INACTIVE;
                    Log.d(mTag, "setCallInactive: cid=" + cid);
                    break;
                }
            }
        }
    }
}
