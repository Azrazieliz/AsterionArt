# Art material fidelity — owner requirement B1-07 (2026-12-02)

**Approved product outcome:** the appearance of materials and phenomena must be convincingly realized in the artwork. Integrate the ability into the learned generation model where possible, with optional refinement if useful. Owner examples: steel, wool, water, fire, skin. The owner did not require a separate "texturifier" application, mandatory filter, photorealism, or a particular neural architecture.

## Engineering interpretation (to validate, not new owner creative constraints)

Material fidelity is broader than an overlay of surface noise. It includes local structure, color and value, optical response, illumination and effects; the artwork's intended technique, material variant, scale and source-authorized appearance determine how those properties are expressed. Preserve Anime linework and stylized rendering where applicable. In Anime the same material knowledge may be expressed by deliberate illustrated shapes rather than simulated microgeometry.

Representative comparison cases (proposed evaluation tasks, not approved scores, taxonomy entries, or training assets):

| Material/phenomenon | Compare in finished visuals |
| --- | --- |
| Steel | Distinct polished, brushed or worn surface appearance; controlled reflection/highlight behavior appropriate to illumination and surface shape. |
| Wool | Fine fiber cues, weave/knit structure when applicable, softer diffuse appearance, folds and scale. |
| Water | Surface motion, transparency/reflection/refraction and coherent depth/highlight behavior according to scene and style. |
| Fire | Readable flame structure, emission, glow and surrounding light interaction consistent with the scene, without replacing geometry. |
| Skin | Appropriate surface treatment, light response, tonal transitions and detail for the chosen illustration style and distance. |

A plain noise/sharpening filter cannot establish this competence. Use real authorized style-consistent source/target examples, material/region labels where meaningful, source-swapped illumination and material pairs, and held-out examples. Train material understanding in the specialist artist and learned inter-model representation, and evaluate generator adaptation through actual finished render comparisons. Use existing DesignField material and lighting authority and independent spatial reference bindings; do not force generic prompt-compilation or invent a compulsory new input.

Compare base generation, trained material-aware generation, and generation plus a region-aware refinement where applicable on matched inputs, seeds, resolutions and style. Record aesthetic and material preference, actual source preservation, geometry/identity/style consistency, unwanted artifacts, compute and memory cost. Refinement must preserve original evidence and must not substitute for learned generation or overwrite protected appearance. Select only on real evidence, and keep rejection/rollback records. No fitting, learned material checkpoint, actual validation or adoption is asserted here. Training datasets and score definitions require their existing approval procedures.
