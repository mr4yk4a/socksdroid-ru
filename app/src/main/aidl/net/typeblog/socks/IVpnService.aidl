package net.typeblog.socks;

interface IVpnService
{
	int getConnectionState();
	String getCountryCode();
	String getActiveProfile();
	boolean isGuarded();
	void setNotificationOptions(boolean persistent, String language);
	void stop();
	void stopIfUnguarded();
}
