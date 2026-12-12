/ip firewall address-list
add list=clients address=192.168.10.0/24
add list=clients address=192.168.20.0/24
add list=clients address=192.168.50.0/24

/ip firewall filter
add chain=input action=drop protocol=tcp dst-port=22,8291 src-address-list=login-blocked
add chain=input action=jump jump-target=logins in-interface=ether4 protocol=tcp dst-port=22,8291 connection-state=new
add chain=input action=accept connection-state=established,related,untracked
add chain=input action=drop connection-state=invalid
add chain=input action=accept protocol=icmp
add chain=input action=accept protocol=udp dst-port=53,67 in-interface-list=LAN
add chain=input action=accept protocol=tcp dst-port=53 in-interface-list=LAN
add chain=input action=accept protocol=tcp dst-port=22,80,8291 src-address=192.168.10.0/24
add chain=input action=drop

add chain=logins action=add-src-to-address-list src-address-list=login-5 address-list=login-blocked address-list-timeout=1h
add chain=logins action=add-src-to-address-list src-address-list=login-4 address-list=login-5 address-list-timeout=1m
add chain=logins action=add-src-to-address-list src-address-list=login-3 address-list=login-4 address-list-timeout=1m
add chain=logins action=add-src-to-address-list src-address-list=login-2 address-list=login-3 address-list-timeout=1m
add chain=logins action=add-src-to-address-list src-address-list=login-1 address-list=login-2 address-list-timeout=1m
add chain=logins action=add-src-to-address-list address-list=login-1 address-list-timeout=1m

add chain=forward action=drop src-address-list=clients out-interface-list=WAN disabled=yes comment=internet-off
add chain=forward action=accept connection-state=established,related,untracked
add chain=forward action=drop connection-state=invalid
add chain=forward action=accept in-interface-list=LAN out-interface-list=WAN
add chain=forward action=accept in-interface-list=WAN connection-nat-state=dstnat
add chain=forward action=accept src-address=192.168.10.0/24 dst-address=192.168.100.0/24
add chain=forward action=accept src-address-list=clients dst-address=192.168.100.20 protocol=tcp dst-port=80,443
add chain=forward action=drop

/ip service
disable telnet,ftp,api,api-ssl
set ssh address=192.168.10.0/24
set winbox address=192.168.10.0/24
set www address=192.168.10.0/24
/ip neighbor discovery-settings
set discover-interface-list=MANAGEMENT
/tool mac-server
set allowed-interface-list=none
/tool mac-server mac-winbox
set allowed-interface-list=MANAGEMENT
/tool bandwidth-server
set enabled=no
/ipv6 settings
set disable-ipv6=yes
