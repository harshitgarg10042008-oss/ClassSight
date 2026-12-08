"""face_eval/adapters/r6_casia.py

R6: FaceNet InceptionResnetV1 pretrained on CASIA-WebFace, cosine distance.
- InceptionResnetV1(pretrained='casia-webface', classify=False)
- Full 512-d native features, L2-normalized
- Cosine distance: 1 - (a @ b)
- Trained on different data (CASIA-WebFace) than VGGFace2, providing a
  complementary recognizer to R1/R2.
"""
from __future__ import annotations

import numpy as np
from PIL import Image

from face_eval.interfaces import RecognizerAdapter


class R6CasiaFaceNetRecognizer(RecognizerAdapter):
    """R6: FaceNet 512-d (CASIA-WebFace), cosine distance."""

    def __init__(self, device: str = "cpu") -> None:
        try:
            import torch
            import torchvision.transforms as T
            from facenet_pytorch import InceptionResnetV1
        except ImportError as e:
            raise ImportError(
                "facenet-pytorch or torch is not installed. Install requirements-eval.txt to use R6."
            ) from e

        self.device = torch.device(device)
        self.model = InceptionResnetV1(pretrained="casia-webface", classify=False).eval().to(self.device)

        self.transform = T.Compose([
            T.Resize((160, 160)),
            T.ToTensor(),
            T.Normalize(mean=[0.5, 0.5, 0.5], std=[0.5, 0.5, 0.5]),
        ])

    @property
    def name(self) -> str:
        return "FaceNet-512d-casia-cosine"

    @property
    def embedding_dim(self) -> int:
        return 512

    @property
    def licence_note(self) -> str:
        return (
            "facenet-pytorch code: MIT. "
            "CASIA-WebFace weights/data: research/non-commercial only — commercial use NOT VERIFIED, needs legal review."
        )

    def embed(self, aligned_face: np.ndarray) -> np.ndarray:
        """Compute 512-d L2-normalized embedding for RGB face crop."""
        import torch

        if isinstance(aligned_face, np.ndarray):
            pil_img = Image.fromarray(aligned_face.astype(np.uint8))
        else:
            pil_img = aligned_face

        tensor = self.transform(pil_img).unsqueeze(0).to(self.device)
        with torch.no_grad():
            emb_512 = self.model(tensor)  # (1, 512)
            emb_512 = emb_512 / torch.norm(emb_512, p=2, dim=1, keepdim=True)
            return emb_512.squeeze(0).cpu().numpy().astype(np.float32)

    def distance(self, a: np.ndarray, b: np.ndarray) -> float:
        """Cosine distance for L2-normalized vectors: 1 - (a @ b)."""
        dot = float(np.dot(a, b))
        return float(max(0.0, 1.0 - dot))
