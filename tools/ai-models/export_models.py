#!/usr/bin/env python3
"""
Exportiert die KI-Modelle für „Automatisches Ausschneiden“ nach ONNX (läuft in der CI, Workflow
ai-models.yml). Ergebnis in <out>:

- yolo11n-seg.onnx  Instanz-Segmentierung (Ultralytics YOLO11n-seg, COCO 80 Klassen, AGPL-3.0):
                     Eingang images [1,3,640,640] RGB 0…1 (Letterbox), Ausgänge output0 [1,116,8400]
                     (Box cx,cy,w,h · 80 Klassen · 32 Maskenkoeffizienten) und output1 [1,32,160,160].
- sam_encoder.onnx   MobileSAM-Bildencoder (TinyViT, Apache-2.0): Eingang image [1,3,1024,1024] RGB 0…255,
                     längste Seite 1024, rechts/unten mit der Mittelwertfarbe aufgefüllt; Normalisierung im
                     Modell. Ausgang image_embeddings [1,256,64,64].
- sam_decoder.onnx   MobileSAM-Maskendecoder mit Prompt-Encoder (Punkte, Box als zwei Eckpunkte, vorherige
                     Maske): wie segment-anything „SamOnnxModel“ (return_single_mask).
"""
import os
import sys

import torch

out = sys.argv[1]
os.makedirs(out, exist_ok=True)

# region YOLO11n-seg
from ultralytics import YOLO

path = YOLO("yolo11n-seg.pt").export(format="onnx", imgsz=640, opset=17, simplify=True, dynamic=False)
os.replace(path, os.path.join(out, "yolo11n-seg.onnx"))
# endregion

# region MobileSAM
sys.path.insert(0, "MobileSAM")
from mobile_sam import sam_model_registry
from mobile_sam.utils.onnx import SamOnnxModel

sam = sam_model_registry["vit_t"](checkpoint="MobileSAM/weights/mobile_sam.pt")
sam.eval()


class Encoder(torch.nn.Module):
    def __init__(self, model):
        super().__init__()
        self.model = model
        self.register_buffer("mean", torch.tensor([123.675, 116.28, 103.53]).view(1, 3, 1, 1))
        self.register_buffer("std", torch.tensor([58.395, 57.12, 57.375]).view(1, 3, 1, 1))

    def forward(self, image):
        return self.model.image_encoder((image - self.mean) / self.std)


with torch.no_grad():
    torch.onnx.export(
        Encoder(sam), torch.zeros(1, 3, 1024, 1024), os.path.join(out, "sam_encoder.onnx"),
        input_names=["image"], output_names=["image_embeddings"], opset_version=17, do_constant_folding=True,
    )

decoder = SamOnnxModel(sam, return_single_mask=True)
embed_dim = sam.prompt_encoder.embed_dim
embed_size = sam.prompt_encoder.image_embedding_size
dummy = {
    "image_embeddings": torch.randn(1, embed_dim, *embed_size, dtype=torch.float),
    "point_coords": torch.randint(low=0, high=1024, size=(1, 5, 2), dtype=torch.float),
    "point_labels": torch.randint(low=0, high=4, size=(1, 5), dtype=torch.float),
    "mask_input": torch.randn(1, 1, 4 * embed_size[0], 4 * embed_size[1], dtype=torch.float),
    "has_mask_input": torch.tensor([1], dtype=torch.float),
    "orig_im_size": torch.tensor([1024, 576], dtype=torch.float),
}
with torch.no_grad():
    torch.onnx.export(
        decoder, tuple(dummy.values()), os.path.join(out, "sam_decoder.onnx"),
        input_names=list(dummy.keys()), output_names=["masks", "iou_predictions", "low_res_masks"],
        dynamic_axes={"point_coords": {1: "num_points"}, "point_labels": {1: "num_points"}},
        opset_version=17, do_constant_folding=True,
    )
# endregion
print("fertig")
