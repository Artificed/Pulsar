/queue simple
add name=servers-high target=192.168.100.0/24 max-limit=60M/80M
add name=servers-normal target=192.168.100.0/24 max-limit=10M/10M disabled=yes
add name=employees-high target=192.168.10.0/24 max-limit=60M/80M
add name=employees-normal target=192.168.10.0/24 max-limit=10M/10M disabled=yes
add name=guests-high target=192.168.20.0/24 max-limit=60M/80M disabled=yes
add name=guests-normal target=192.168.20.0/24 max-limit=10M/10M
add name=wireless-high target=192.168.50.0/24 max-limit=60M/80M disabled=yes
add name=wireless-normal target=192.168.50.0/24 max-limit=10M/10M
