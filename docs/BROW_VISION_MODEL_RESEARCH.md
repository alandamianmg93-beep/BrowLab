# Brow Vision — model and dataset research gate

**Date checked:** 26 December 2026  
**Product requirement:** personal and professional BrowLab modes, local-first inference, adaptable to different brow morphologies.

## Finding

A semantic face parser can be a useful first stage because it can return separate pixel masks for the left and right eyebrow regions. It does **not** detect individual hair filaments, their exact growth direction, density or follicle-level structure. Those need a more specialized vision model and a separate evaluation protocol.

### Candidate technology

The public `yakhyo/face-parsing` project provides BiSeNet and SegFormer models that segment facial parts, including left and right brow classes. Its README reports 13.3M parameters and a 53 MB ResNet18 checkpoint, and reports a LaPa F1 score of 74.7 averaged over brows, eyes, nose, lips and mouth. This score is not a brow-only score and is not a guarantee for BrowLab's users.

The LiteRT Community model card describes a 19-class BiSeNet model with Android GPU inference and a 53 MB model. This is technically promising for an on-device prototype, but deployment performance and compatibility must be measured on the REDMAGIC 9S Pro rather than inferred from another device.

## Licensing gate — do not ship these weights in the professional product yet

- The face-parsing model says it was trained on CelebAMask-HQ. The CelebAMask-HQ project states that the dataset is available for non-commercial research only and prohibits commercial exploitation of images and derived data.
- The LaPa face-parsing dataset contains more than 22,000 annotated images, but its repository also states non-commercial-only terms.
- The LiteRT model card identifies its code/weight source as MIT, but that alone does not resolve the underlying training-data restrictions. Until the weight authors provide explicit written commercial-use permission or a clear independent license chain, BrowLab must not rely on it for a commercial/professional release.
- Small public eyebrow datasets with more permissive listings exist, but the examples found in this review are not sufficient evidence of broad generalization: one eyebrow instance dataset lists 40 images and no released model; another face-part dataset lists 326 images and a model with reported mAP@50 of 32.1%, precision 54.4% and recall 46.1%. These are not acceptable release baselines.

## Recommended path

1. Keep Face Landmarker for facial geometry only; never label its landmarks as detected brow hair.
2. Build or license an eyebrow-specific training/evaluation dataset with explicit commercial rights and informed participant consent.
3. Annotate separate left/right brow-region masks first. If individual visible hairs are required, collect a finer annotation type rather than assuming a semantic brow mask is enough.
4. Record image conditions and relevant variation: skin appearance, brow/hair color, sparse/dense brows, makeup, tint/tattoo, lighting, pose, occlusion and camera quality.
5. Split train/validation/test by person, not by adjacent frames of the same recording.
6. Evaluate both pixel masks and downstream geometry: IoU/Dice and boundary error for region segmentation; landmark/curve error and abstention rate for six-anchor geometry; results by condition subgroup.
7. Deploy a quantized LiteRT/TFLite model only after model-size, latency, memory, thermal and accuracy tests on the target phone.
8. Require per-region confidence and manual correction. On uncertain masks, do not draw intervention or removal zones.

## References checked

- Face parsing implementation, model classes, checkpoints and reported results: https://github.com/yakhyo/face-parsing
- CelebAMask-HQ dataset agreement: https://github.com/switchablenorms/CelebAMask-HQ
- LaPa dataset and its license statement: https://github.com/jd-opensource/lapa-dataset
- LiteRT BiSeNet model card and Android inference approach: https://huggingface.co/litert-community/BiSeNet-Face-Parsing-LiteRT
- Public small eyebrow dataset example: https://universe.roboflow.com/abhik-maiti-idfqa/eyebrow-wkniw
- Public face-part dataset/model example: https://universe.roboflow.com/jannah-1gsfe/facepart

## Release rule

No brow segmentation model is included in BrowLab until its weights and training data have an acceptable license for the intended product use, its exact version/hash is recorded, and it passes a representative held-out test. A face-parser mask must not be marketed as individual hair detection.
