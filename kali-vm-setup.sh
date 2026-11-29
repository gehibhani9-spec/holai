#!/data/data/com.termux/files/usr/bin/bash
set -e
termux-setup-storage || true
pkg update -y
pkg install -y qemu-system-x86_64-headless qemu-utils qemu-common openssh sshpass || pkg install -y qemu-system-x86_64 qemu-utils qemu-common openssh sshpass
mkdir -p ~/kali
V=$(find /sdcard/Download -iname "*kali*.vmdk" | head -1)
if [ -z "$V" ]; then echo "No Kali .vmdk found in /sdcard/Download. Extract the Kali VMware .7z there first."; exit 1; fi
echo "Converting $V (needs about 15 GB free and takes a while)..."
qemu-img convert -p -O qcow2 "$V" ~/kali/kali.qcow2
cat > ~/kali/start.sh <<'EOF'
#!/data/data/com.termux/files/usr/bin/bash
termux-wake-lock 2>/dev/null
pkill qemu-system-x86_64 2>/dev/null
qemu-system-x86_64 -machine q35 -m 2048 -smp 4 -cpu qemu64 -accel tcg,thread=multi \
  -drive file=$HOME/kali/kali.qcow2,format=qcow2,if=ide \
  -netdev user,id=n0,hostfwd=tcp::2222-:22 -device e1000,netdev=n0 \
  -vga std -device qemu-xhci -device usb-tablet \
  -display none -vnc :0 -daemonize
EOF
chmod +x ~/kali/start.sh
mkdir -p ~/.termux
grep -q allow-external-apps ~/.termux/termux.properties 2>/dev/null || echo "allow-external-apps=true" >> ~/.termux/termux.properties
echo "Done. Fully restart Termux, then tap START KALI in Ultron."
