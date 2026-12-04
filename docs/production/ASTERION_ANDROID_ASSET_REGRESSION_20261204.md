# Native Android asset qualification correction

The exact Astra checkpoint `30c5b35269b97b922eeb9b84a4784fcd17567ebb`
used shared runtime `e78547c3fae109b0f55f43095d6f28b1b6d9e6b3`.
Run [47370358465](https://github.com/Azrazieliz/AsterionArt/actions/runs/47370358465)
built both APKs and passed the native picker, shared representations/all family
profiles, ordinary publication authoring, and tailored computational workspace
steps. Its new static-asset UI step failed before testing orbit or reopen.

## Observed failure

Job `145175340840` reported:

```text
AssertionError: ('Authored asset', (24, 167, 296, 193))
```

The captured `asset-semantic-authority.xml` identifies separate actual nodes:

| Node | Class | Bounds |
|---|---|---|
| Authored asset | android.widget.TextView | [24,167][296,193] |
| Surface study; select a visible surface to inspect its authored meaning | android.widget.ImageView | [24,202][296,560] |
| Select Original authored surface | android.widget.Button | [99,328][230,480] |

The harness selected the panel heading as its crop target. The original
`height > 100` assertion correctly rejected that 26-pixel heading. The native
image and actual selectable geometry were present in the accessibility tree;
this evidence alone does not establish subsequent orbit, exact reopen or visual
quality.

The exact evidence ZIP is artifact `15860682260`, SHA-256
`2e7976558b7612ca3f446f1058d1341dee0c8dea74ead0850d28df5012235c8c`.

## Correction and retained gates

The asset test now selects the authored surface's actual semantic image label
and explicitly requires `android.widget.ImageView`. It returns to the same
native workspace scroll position before every crop, so scrolling to an orbit
control cannot masquerade as changed geometry or prevent exact reopen
comparison. The existing image-size, changed-orbit, identical-fresh-reopen and
unchanged-source assertions remain mandatory. No runtime rendering assertion
was removed or weakened.

Local validation uses the recorded actual XML to establish that the corrected
selector identifies the 358-pixel native image. Execution of the corrected gate
requires its own exact workflow result. This tiny authored asset remains a
transport and interaction fixture, separate from the independent textured
Lantern asset and from specialist artistic qualification.
