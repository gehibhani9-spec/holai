# Kali setup (do once, in Termux)
1. Install Termux and the Kali NetHunter Rootless app from kali.org/docs/nethunter/nethunter-rootless (official). It provides the `nethunter` command.
2. Install the "NetHunter KeX" app (VNC client), then in Termux run: nethunter kex passwd
3. In Termux: mkdir -p ~/.termux && echo "allow-external-apps=true" >> ~/.termux/termux.properties, then restart Termux.
4. Android Settings > Apps > Ultron > Permissions > allow "Run commands in Termux environment".
After that: say "my hacker", then "install nmap", then "confirm". "open desktop" or admin > START KALI starts the desktop.
