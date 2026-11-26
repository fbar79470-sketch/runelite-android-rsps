# Private servers (TSPS gateway, RSProx targets)

The app can run against a private server instead of Jagex's. Create `custom-server.properties`:

```properties
jav_config = http://192.168.1.20:43594/gateway/jav_config.ws
modulus    = <hex RSA modulus of the server>
```

and put it in the app's external files folder (the app creates it on first launch):

```sh
adb push custom-server.properties /sdcard/Android/data/net.runelite.mp/files/
```

Remove the file to go back to the normal game. Changing `modulus` rebuilds the client once (about 20 s).

## What the app does in this mode

- passes `--jav_config <url>` to RuneLite, so the client loads the server's config and world;
- patches the client's login RSA modulus to yours while it prepares the client (the same patch
  RSProx applies to the desktop client), cached separately from the stock client;
- does **not** use a Jagex account: no session renewal, no `JX_*` tokens in the login block, and
  no connection to Jagex's servers for the startup net check;
- fails with an error when the file is invalid or the jav_config can't be fetched. It never falls
  back to the real game.

## Values for a TSPS gateway

Run `yarn start` and `yarn gateway` on the host. `yarn gateway` prints the jav_config URL and the
modulus; they are the same values an RSProx target uses (`jav_config_url`, `modulus`). For a phone
on the network, set `PUBLIC_HOST` to the host's LAN address and `GATEWAY_BIND_HOST=0.0.0.0` in the
TSPS `.env`, and make `WEBSOCKET_PORT` and `GATEWAY_PORT` reachable. The app allows cleartext HTTP.

The gateway only accepts the desktop client type. This app runs RuneLite's desktop game client, so it should be accepted; this hasn't been confirmed on a device.

## Notes

- The modulus patch looks for the official modulus as a long hex or decimal string constant in the
  client. If a revision stores it differently, preparing the client fails with the lengths of the
  long constants it saw, instead of starting a client that can't log in.
- To go through RSProx instead of straight to the gateway, the app needs the address RSProx's
  patched client connects to and the public key that client uses. That path hasn't been tested.
