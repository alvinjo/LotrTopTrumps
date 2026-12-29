# Going live

The site runs on one small Ubuntu server. Caddy handles HTTPS and passes everything on to the app.

## 1. Get a server
Oracle Cloud's Always Free tier:
1. Sign up and choose **UK South (London)** as the home region. It can't be changed later.
2. Create an instance with **Ubuntu 24.04** and the **VM.Standard.A1.Flex** shape, with 1 OCPU and 6 GB of memory. If there is no room for one, try again later.
3. Save the SSH key it gives you, and reserve its public IP address so it can't change.
4. In the network's security list, allow TCP ports 80 and 443 from `0.0.0.0/0`.

Oracle can stop free servers that are mostly idle. The uptime check below will tell you.

## 2. Point the name at it
Where the domain's DNS is managed, add an **A record** for `trumps` with the server's IP address.

## 3. Set it up
From the main folder, with the pages and jar built (see the [README](/README.md)):
```
scp -r deploy target/Lotr-1.0-SNAPSHOT.jar ubuntu@<ip>:
ssh ubuntu@<ip>
sudo bash deploy/setup.sh
sudo toptrumps-update Lotr-1.0-SNAPSHOT.jar
```

## 4. Watch it
- Point a free uptime checker at `https://trumps.bojji.co.uk/api/health`, with email alerts.
- `journalctl -u toptrumps -f` shows the log, with a line every five minutes while people are playing.

## Updating from GitHub
Add these secrets under Settings, Secrets and variables, Actions:
- `SERVER`: `ubuntu@<ip>`
- `SSH_KEY`: a private key made only for this, with its public half in the server's `~/.ssh/authorized_keys`
- `KNOWN_HOSTS`: the output of `ssh-keyscan <ip>`

Then run **Build** from the Actions tab on `master` with "Put this version live" ticked. This ends any games in progress. If the new version doesn't start, the last one is put back.

## Limits
They are listed in `Limits.java`. To change one, add it to `ExecStart` in `toptrumps.service`, such as `--toptrumps.limits.lobbies=100`.
