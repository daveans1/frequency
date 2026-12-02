# Remote config

`v1.json` is the file every installed copy of Frequency reads, at most once a day, once it is
published on GitHub Pages (phase 4b). It can only change the known values below and never runs
code. If it can't be fetched or doesn't pass the checks, the app uses its last good copy and then
its built-in defaults (`RemoteConfig.Default` in `core/datastore`).

| Key | What it does |
|---|---|
| `schemaVersion` | Must be `1`. Any other number is ignored, so a future format can't confuse older apps. |
| `minAppVersionCode` | Versions below this show an "update Frequency" message. |
| `streamClientOrder` | The order YouTube clients are tried for stream links. Move a broken client down or remove it. Names are capital letters, digits and `_`; at most 20. |
| `features.readComments` | Show YouTube comments. |
| `features.postComments` | Allow posting, replying and liking. Turn off if YouTube changes the endpoint; reading keeps working. |
| `features.commentDots` | Draw comment dots on the seek bar. |
| `message` | Optional banner: `{"id": "playback-2027-01", "text": "Playback is down right now. A fix is coming.", "kind": "playback"}`. `kind` is `info`, `playback` or `update`. Text up to 280 characters. Change `id` for each new message. |

A unit test (`RemoteConfigParserTest`) checks that this file parses and matches the built-in defaults.
