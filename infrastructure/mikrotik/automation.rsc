:global smtpUser
:global smtpPassword
:global backupPassword

/system clock
set time-zone-name=Asia/Jakarta
/system ntp client
set enabled=yes
/system ntp client servers
add address=pool.ntp.org

/tool e-mail
set server=smtp.gmail.com port=465 tls=yes certificate-verification=yes from=$smtpUser user=$smtpUser password=$smtpPassword

/ppp secret
add name=router-backup password=$backupPassword disabled=yes

/system script
add name=internet-on policy=read,write source={
    /ip firewall filter disable [find comment="internet-off"]
}
add name=internet-off policy=read,write source={
    /ip firewall filter enable [find comment="internet-off"]
}
add name=daily-backup policy=ftp,read,write,policy,test,sensitive source={
    :local backupName ("pulsar-" . [/system clock get date])
    /system backup save name=$backupName password=[/ppp secret get [find name="router-backup"] password]
    /export file=$backupName
    :delay 10s
    /tool e-mail send to=[/tool e-mail get from] subject=("Router backup " . $backupName) body="The backup and the export are attached." file=($backupName . ".backup," . $backupName . ".rsc")
    :delay 60s
    /file remove [find name=($backupName . ".backup")]
    /file remove [find name=($backupName . ".rsc")]
}

/system scheduler
add name=internet-on start-time=07:00:00 interval=1d on-event=internet-on policy=read,write
add name=internet-off start-time=19:00:00 interval=1d on-event=internet-off policy=read,write
add name=daily-backup start-time=02:00:00 interval=1d on-event=daily-backup policy=ftp,read,write,policy,test,sensitive
