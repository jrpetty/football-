GAUNTLET - READ ME FIRST
========================

No typing needed. Just clicks.

1. Right-click the Gauntlet zip file, choose "Properties", tick "Unblock" at the bottom, press OK.
   (Windows "Smart App Control" blocks downloaded files otherwise. Don't turn Smart App Control off.)
   Then right-click the zip again, choose "Extract All...", then press "Extract".

2. Open the folder and double-click "start-gauntlet.bat".
   If Windows says "Windows protected your PC", click "More info", then "Run anyway".
   If it asks to install Node.js, press Y, then double-click start-gauntlet.bat again when it's done.
   Keep the black window open while you use Gauntlet.

3. Your browser opens on Home ("Let's get you set up"). Press the big "Add a key" button,
   then paste your API key into the big box (click in it and press Ctrl+V).
   No key yet? Press "Get an OpenRouter key": one key works for every AI.

4. Click "Home" in the menu on the left and follow the next big button:
   "Run the 2p Quick Check", then "See the results", then "Open the Presenter".
   Lost? Press "How to use Gauntlet" near the bottom of the menu, or "Help" at the top of any page.
   Want every tool? Press "Show all tools" at the bottom of the menu.

5. Next time: double-click "Gauntlet" on your desktop.

6. To update: unblock the new zip (step 1), extract it anywhere and double-click its start-gauntlet.bat.
   Your keys, runs and settings are kept (they live in C:\Users\<you>\AppData\Roaming\Gauntlet).

Blocked even after Unblock? Open the extracted folder, click the address bar, type powershell,
   press Enter, paste:  Get-ChildItem -Recurse | Unblock-File   press Enter, then try again.

Smart App Control still blocks start-gauntlet.bat? Skip it: in the Gauntlet folder click the
   address bar, type powershell, press Enter, paste this line and press Enter:
   node scripts\prepare.mjs; Start-Process node 'src\cli.ts serve'; Start-Sleep 5; Start-Process http://localhost:7777

Stuck? Open SETUP-WINDOWS.md (right-click, Open with, Notepad) for the troubleshooting list.
