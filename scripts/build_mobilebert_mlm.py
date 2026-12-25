#!/usr/bin/env python3
"""Build RightSwipe's masked-word model: MobileBERT (uncased English) with its word head.

The ONNX Community export (onnx-community/mobilebert-uncased-ONNX) stops at the hidden
states, so it cannot score vocabulary words at a masked position. This script appends
Google's own prediction head from google/mobilebert-uncased (Apache 2.0):

    h      = LayerNorm(ReLU(hidden @ K + kb))             (512 -> 512)
    logits = h @ concat(word_embeddings^T, dense) + bias  (512 -> 30,522)

and quantises the large final matrix to 8 bits (the 512x512 transform stays float: 8-bit
there collapsed every prediction to the same words in testing).

Usage: build_mobilebert_mlm.py <encoder_int8.onnx> <tf_model.h5> <out.onnx>
Needs: onnx, onnxruntime, h5py, numpy.
"""
import sys

import h5py
import numpy as np
import onnx
from onnx import TensorProto, helper, numpy_helper
from onnxruntime.quantization import QuantType, quantize_dynamic

HEAD = "predictions___cls/tf_mobile_bert_for_pre_training/predictions___cls/predictions/"


def main(encoder_path: str, h5_path: str, out_path: str) -> None:
    model = onnx.load(encoder_path)
    f = h5py.File(h5_path, "r")

    def w(key):
        return np.array(f[HEAD + key]).astype(np.float32)

    weights = {
        "mlm_K": w("transform/dense/kernel:0"),
        "mlm_kb": w("transform/dense/bias:0"),
        "mlm_gamma": w("transform/LayerNorm/gamma:0"),
        "mlm_beta": w("transform/LayerNorm/beta:0"),
        "mlm_W": np.concatenate([w("decoder/weight:0").T, w("dense/weight:0")], 0),
        "mlm_b": w("bias:0"),
        "mlm_eps": np.array(1e-12, np.float32),
    }
    g = model.graph
    for name, arr in weights.items():
        g.initializer.append(numpy_helper.from_array(arr, name))
    node = helper.make_node
    g.node.extend([
        node("MatMul", ["last_hidden_state", "mlm_K"], ["mlm_t0"], name="mlm_transform_matmul"),
        node("Add", ["mlm_t0", "mlm_kb"], ["mlm_t1"]),
        node("Relu", ["mlm_t1"], ["mlm_t2"]),
        node("ReduceMean", ["mlm_t2"], ["mlm_mu"], axes=[-1], keepdims=1),
        node("Sub", ["mlm_t2", "mlm_mu"], ["mlm_c"]),
        node("Mul", ["mlm_c", "mlm_c"], ["mlm_c2"]),
        node("ReduceMean", ["mlm_c2"], ["mlm_var"], axes=[-1], keepdims=1),
        node("Add", ["mlm_var", "mlm_eps"], ["mlm_ve"]),
        node("Sqrt", ["mlm_ve"], ["mlm_sd"]),
        node("Div", ["mlm_c", "mlm_sd"], ["mlm_nrm"]),
        node("Mul", ["mlm_nrm", "mlm_gamma"], ["mlm_g"]),
        node("Add", ["mlm_g", "mlm_beta"], ["mlm_h"]),
        node("MatMul", ["mlm_h", "mlm_W"], ["mlm_l0"], name="mlm_decoder_matmul"),
        node("Add", ["mlm_l0", "mlm_b"], ["logits"]),
    ])
    del g.output[:]
    g.output.append(helper.make_tensor_value_info(
        "logits", TensorProto.FLOAT, ["batch_size", "sequence_length", 30522]))
    tmp = out_path + ".fp.onnx"
    onnx.save(model, tmp)
    quantize_dynamic(tmp, out_path, weight_type=QuantType.QInt8,
                     nodes_to_quantize=["mlm_decoder_matmul"], per_channel=True)


if __name__ == "__main__":
    if len(sys.argv) != 4:
        sys.exit(__doc__)
    main(*sys.argv[1:])
