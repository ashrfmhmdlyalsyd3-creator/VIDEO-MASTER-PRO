"""Builds app/src/main/assets/esrgan.onnx from the official Real-ESRGAN weights (BSD-3-Clause)."""
import hashlib, urllib.request
import torch
from torch import nn
from torch.nn import functional as F

URL = "https://github.com/xinntao/Real-ESRGAN/releases/download/v0.2.5.0/realesr-general-x4v3.pth"
SHA = "8dc7edb9ac80ccdc30c3a5dca6616509367f05fbc184ad95b731f05bece96292"

class Net(nn.Module):  # SRVGGNetCompact
    def __init__(self):
        super().__init__()
        layers = [nn.Conv2d(3, 64, 3, 1, 1), nn.PReLU(64)]
        for _ in range(32):
            layers += [nn.Conv2d(64, 64, 3, 1, 1), nn.PReLU(64)]
        layers.append(nn.Conv2d(64, 48, 3, 1, 1))
        self.body = nn.ModuleList(layers)

    def forward(self, x):
        out = x
        for layer in self.body:
            out = layer(out)
        return F.pixel_shuffle(out, 4) + F.interpolate(x, scale_factor=4, mode="nearest")

urllib.request.urlretrieve(URL, "weights.pth")
assert hashlib.sha256(open("weights.pth", "rb").read()).hexdigest() == SHA, "unexpected weights file"
net = Net().eval()
net.load_state_dict(torch.load("weights.pth", map_location="cpu", weights_only=True)["params"])
torch.onnx.export(net, torch.rand(1, 3, 64, 64), "app/src/main/assets/esrgan.onnx", opset_version=17,
                  input_names=["input"], output_names=["output"], dynamo=False,
                  dynamic_axes={"input": {2: "h", 3: "w"}, "output": {2: "H", 3: "W"}})
