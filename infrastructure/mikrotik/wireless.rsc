:global wirelessKey
:global hotspotUser
:global hotspotPassword
:global hotspotMembers

/interface wireless security-profiles
add name=pulsar mode=dynamic-keys authentication-types=wpa2-psk unicast-ciphers=aes-ccm group-ciphers=aes-ccm wpa2-pre-shared-key=$wirelessKey
/interface wireless
set wlan1 mode=ap-bridge ssid="PuLsar-BOX1" security-profile=pulsar band=2ghz-b/g/n country=indonesia frequency=auto wps-mode=disabled disabled=no

/ip hotspot profile
add name=pulsar hotspot-address=192.168.50.1 dns-name=wifi.pulsar.local login-by=http-chap
/ip hotspot
add name=wireless interface=wlan1 address-pool=wireless profile=pulsar disabled=no
/ip hotspot user profile
add name=members shared-users=1
/ip hotspot user
add name=$hotspotUser password=$hotspotPassword
:foreach initials,password in=$hotspotMembers do={
    /ip hotspot user add name=$initials password=$password profile=members
}
