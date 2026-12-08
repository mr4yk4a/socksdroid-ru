package net.typeblog.socks.util;

public class Constants
{
    public static final String DEFAULT_PROFILE = "Default";
    public static final int VPN_IDLE = 0, VPN_CONNECTING = 1, VPN_CONNECTED = 2,
            VPN_DISCONNECTING = 3, VPN_FAILED = 4, VPN_BLOCKED = 5;

    public static final String ROUTE_ALL = "all",
            ROUTE_CHN = "chn";

    private static final String INTENT_PREFIX = "SOCKS";
    public static final String INTENT_NAME = INTENT_PREFIX + "NAME",
            INTENT_LANGUAGE = INTENT_PREFIX + "LANGUAGE",
            INTENT_PERSISTENT_NOTIFICATION = INTENT_PREFIX + "NOTIFICATION",
            INTENT_SERVER = INTENT_PREFIX + "SERV",
            INTENT_PORT = INTENT_PREFIX + "PORT",
            INTENT_USERNAME = INTENT_PREFIX + "UNAME",
            INTENT_PASSWORD = INTENT_PREFIX + "PASSWD",
            INTENT_ROUTE = INTENT_PREFIX + "ROUTE",
            INTENT_DNS = INTENT_PREFIX + "DNS",
            INTENT_DNS_PORT = INTENT_PREFIX + "DNSPORT",
            INTENT_PER_APP = INTENT_PREFIX + "PERAPP",
            INTENT_APP_BYPASS = INTENT_PREFIX + "APPBYPASS",
            INTENT_APP_LIST = INTENT_PREFIX + "APPLIST",
            INTENT_IPV6_PROXY = INTENT_PREFIX + "IPV6",
            INTENT_WEBRTC_PROTECTION = INTENT_PREFIX + "WEBRTC",
            INTENT_KILL_SWITCH = INTENT_PREFIX + "KILLSWITCH",
            INTENT_UDP_GW = INTENT_PREFIX + "UDPGW";

    public static final String PREF = "profile",
            PREF_UI_LANGUAGE = "ui_language",
            PREF_PERSISTENT_NOTIFICATION = "persistent_notification",
            PREF_PROFILE = "profile",
            PREF_LAST_PROFILE = "last_profile",
            PREF_SERVER_IP = "server_ip",
            PREF_SERVER_PORT = "server_port",
            PREF_IPV6_PROXY = "ipv6_proxy",
            PREF_UDP_PROXY = "udp_proxy",
            PREF_UDP_GW = "udp_gw",
            PREF_AUTH_USERPW = "auth_userpw",
            PREF_AUTH_USERNAME = "auth_username",
            PREF_AUTH_PASSWORD = "auth_password",
            PREF_ADV_ROUTE = "adv_route",
            PREF_ADV_DNS = "adv_dns",
            PREF_ADV_DNS_PORT = "adv_dns_port",
            PREF_ADV_PER_APP = "adv_per_app",
            PREF_ADV_APP_BYPASS = "adv_app_bypass",
            PREF_ADV_APP_LIST = "adv_app_list",
            PREF_ADV_WEBRTC_PROTECTION = "adv_webrtc_protection",
            PREF_ADV_KILL_SWITCH = "adv_kill_switch",
            PREF_ADV_AUTO_CONNECT = "adv_auto_connect";
}
