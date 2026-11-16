/tool graphing
set store-every=hour
/tool graphing interface
add interface=all allow-address=192.168.10.0/24 store-on-disk=yes
/tool graphing resource
add allow-address=192.168.10.0/24 store-on-disk=yes
/tool graphing queue
add allow-address=192.168.10.0/24 store-on-disk=yes
