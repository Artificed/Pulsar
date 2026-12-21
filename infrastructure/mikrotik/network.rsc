/system identity set name=pulsar-router

/interface bridge
add name=servers
/interface bridge port
add bridge=servers interface=ether2
add bridge=servers interface=ether3

/interface list
add name=WAN
add name=LAN
add name=MANAGEMENT
/interface list member
add list=WAN interface=ether1
add list=LAN interface=servers
add list=LAN interface=ether4
add list=LAN interface=ether5
add list=LAN interface=wlan1
add list=MANAGEMENT interface=ether4

/ip address
add address=192.168.100.1/24 interface=servers
add address=192.168.10.1/24 interface=ether4
add address=192.168.20.1/24 interface=ether5
add address=192.168.50.1/24 interface=wlan1

/ip pool
add name=employees ranges=192.168.10.10-192.168.10.200
add name=guests ranges=192.168.20.10-192.168.20.200
add name=wireless ranges=192.168.50.2-192.168.50.50

/ip dhcp-server
add name=employees interface=ether4 address-pool=employees lease-time=8h disabled=no
add name=guests interface=ether5 address-pool=guests lease-time=1h disabled=no
add name=wireless interface=wlan1 address-pool=wireless lease-time=1h disabled=no
/ip dhcp-server network
add address=192.168.10.0/24 gateway=192.168.10.1 dns-server=192.168.10.1 domain=pulsar.local
add address=192.168.20.0/24 gateway=192.168.20.1 dns-server=192.168.20.1 domain=pulsar.local
add address=192.168.50.0/24 gateway=192.168.50.1 dns-server=192.168.50.1 domain=pulsar.local

/ip dns
set servers=1.1.1.1,9.9.9.9 allow-remote-requests=yes
/ip dns static
add name=app.pulsar.local address=192.168.100.20
add name=grafana.pulsar.local address=192.168.100.20
add name=argocd.pulsar.local address=192.168.100.20
add name=registry.pulsar.local address=192.168.100.51

/ip firewall nat
add chain=srcnat action=masquerade out-interface-list=WAN
add chain=dstnat action=dst-nat in-interface-list=WAN protocol=tcp dst-port=80 to-addresses=192.168.100.20
add chain=dstnat action=dst-nat in-interface-list=WAN protocol=tcp dst-port=443 to-addresses=192.168.100.20
