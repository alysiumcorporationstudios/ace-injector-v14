package com.nusantara.mdevz.tunnel.vpn;

import android.os.Parcelable;
import android.os.Parcel;

public class TunnelVpnSettings
implements Parcelable {

        public String mSocksServer;
        public boolean mDnsForward;
        public String[] mDnsResolver;
        public String mUdpResolver;
        public String[] mExcludeIps;
        public boolean mUdpDnsRelay;

        public boolean mEnableFilterApps;
        public boolean mFilterBypassMode;
        public String[] mFilterApps;
        public boolean mTetheringSubnet;
        public boolean bypass;

        /**
         * Optional in-app DNS gateway ("127.0.0.1:port") started by the caller
         * When set, tun2socks forwards DNS payloads here instead of starting
         * pdnsd (whose upstream queries were captured by the VPN and dropped).
         */
        public String mDnsGateway;

        /**
         * V2Ray path: route the TUN through the bundled hev-socks5-tunnel AAR
         * (TCP + UDP over SOCKS5) instead of badvpn tun2socks (TCP-only).
         * UDP and DNS then flow through the Xray SOCKS inbound.
         */
        public boolean mUseHevTunnel;

        public TunnelVpnSettings(String socksServer, boolean dnsForward, String[] dnsResolver,
                                                         boolean udpDnsRelay, String udpResolver, String[] excludeIps,
                                                         boolean enableFilterApps, boolean filterBypassMode, String[] filterApps,
                                                         boolean enableTethering, boolean useBypass)
        {
                this(socksServer, dnsForward, dnsResolver, udpDnsRelay, udpResolver, excludeIps,
                        enableFilterApps, filterBypassMode, filterApps, enableTethering, useBypass, null);
        }

        public TunnelVpnSettings(String socksServer, boolean dnsForward, String[] dnsResolver,
                                                         boolean udpDnsRelay, String udpResolver, String[] excludeIps,
                                                         boolean enableFilterApps, boolean filterBypassMode, String[] filterApps,
                                                         boolean enableTethering, boolean useBypass, String dnsGateway)
        {
                mSocksServer = socksServer;
                mDnsForward = dnsForward;
                mUdpDnsRelay = udpDnsRelay;
                mDnsResolver = dnsResolver;
                mUdpResolver = udpResolver;
                mExcludeIps = excludeIps;

                mEnableFilterApps = enableFilterApps;
                mFilterBypassMode = filterBypassMode;
                mFilterApps = filterApps;
                bypass = useBypass;
                mTetheringSubnet = enableTethering;
                mDnsGateway = dnsGateway;
        }

        @Override
        public int describeContents() {
                return 0;
        }

        @Override
        public void writeToParcel(Parcel dest, int flags) {
                dest.writeString(mSocksServer);
                dest.writeInt(mDnsForward ? 1 : 0);
                dest.writeInt(mUdpDnsRelay ? 1 : 0);
                dest.writeStringArray(mDnsResolver);
                dest.writeString(mUdpResolver);
                dest.writeStringArray(mExcludeIps);
                dest.writeInt(mFilterBypassMode ? 1 : 0);
                dest.writeStringArray(mFilterApps);
                dest.writeInt(mEnableFilterApps ? 1 : 0);
                dest.writeInt(mTetheringSubnet ? 1 : 0);
                dest.writeInt(bypass ? 1 : 0);
                dest.writeString(mDnsGateway);
                dest.writeInt(mUseHevTunnel ? 1 : 0);
        }

        public TunnelVpnSettings(Parcel in) {
                mSocksServer = in.readString();
                mDnsForward = in.readInt() == 1;
                mUdpDnsRelay = in.readInt() == 1;
                mDnsResolver = in.createStringArray();
                mUdpResolver = in.readString();
                mExcludeIps = in.createStringArray();
                mFilterBypassMode = in.readInt() == 1;
                mFilterApps = in.createStringArray();
                mEnableFilterApps = in.readInt() == 1;
                mTetheringSubnet = in.readInt() == 1;
                bypass = in.readInt() == 1;
                mDnsGateway = in.readString();
                mUseHevTunnel = in.readInt() == 1;
        }

        public static final Creator<TunnelVpnSettings> CREATOR
        = new Creator<TunnelVpnSettings>() {
                public TunnelVpnSettings createFromParcel(Parcel in) {
                        return new TunnelVpnSettings(in);
                }

                public TunnelVpnSettings[] newArray(int size) {
                        return new TunnelVpnSettings[size];
                }
        };
}
