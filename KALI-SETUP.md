# Kali VM (QEMU) setup, do once
1. Download the official Kali VMware image (.7z) from kali.org/get-kali, extract it with ZArchiver into /sdcard/Download so a kali*.vmdk file is there.
2. Install a VNC viewer app, such as AVNC.
3. Use Termux from F-Droid or GitHub (not Play Store). In Termux run: bash ~/holai/kali-vm-setup.sh
4. Fully restart Termux. In Android Settings > Apps > Ultron > Permissions, allow "Run commands in Termux environment".
5. Tap START KALI in Ultron (or say "my hacker" then "open desktop"). Wait a few minutes for the first boot, then connect your VNC app to localhost:5900. Login: kali / kali.
6. For voice installs ("install nmap" then "confirm"), run once inside Kali: sudo systemctl enable --now ssh
Say "shut down kali" in Kali mode to stop the VM. It runs emulated, so expect it to be slow.
