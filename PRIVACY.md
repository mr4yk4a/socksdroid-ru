## Privacy policy for SocksDroid

SocksDroid is a generic VPN application that connects to a SOCKS5 server specified by the user.
This SocksDroid fork checks the exit country once after opening a VPN session. It requests
`https://ipinfo.io/country` through the configured SOCKS5 server. IPinfo sees the
outbound IP of that proxy connection. Proxy credentials are used for authentication
with the SOCKS5 server and are never included in the HTTPS request to IPinfo.
See [IPinfo's privacy policy](https://ipinfo.io/privacy-policy) for its data practices.

With Kill Switch enabled, SocksDroid checks tunnel availability by attempting
a SOCKS5 connection to the DNS resolver configured in the profile. DNS queries
also use the configured SOCKS5 server while Kill Switch is enabled.

As a VPN application SocksDroid forwards all or some of the device's network traffic to the server specified,
so it is important that the user trusts this server. In particular if the server is maintained by a third-party
VPN provider, this provider will be able to read or modify data transmitted from any application using non-encrypted
protocols or block access to applications using encrypted protocols.
This is not specific to SocksDroid, any VPN application has the same concerns.

SocksDroid is [open source](https://github.com/bndeff/socksdroid), which makes it easier to review its security
by independent researchers.
