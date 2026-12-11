package com.classsight.service.crypto;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Canonical, deterministic byte serialization of a face embedding
 * ({@code List<Double>}, 128-d in practice). The SAME encoding is used for
 * encryption, SHA-256 verification, and gallery rebuild so ciphertext always
 * round-trips to bit-identical doubles.
 *
 * Format: int32 element count (big-endian) followed by each element as an
 * IEEE-754 double via {@link DataOutputStream#writeDouble(double)}.
 */
public final class EmbeddingCodec {

    private EmbeddingCodec() {
    }

    public static byte[] serialize(List<Double> embedding) {
        if (embedding == null) {
            throw new CryptoException("Cannot serialize null embedding");
        }
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream(embedding.size() * 8 + 4);
            DataOutputStream out = new DataOutputStream(bytes);
            out.writeInt(embedding.size());
            for (Double value : embedding) {
                if (value == null) {
                    throw new CryptoException("Embedding contains a null element");
                }
                out.writeDouble(value);
            }
            out.flush();
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("Embedding serialization failed", e);
        }
    }

    public static List<Double> deserialize(byte[] data) {
        if (data == null) {
            return null;
        }
        try {
            java.io.DataInputStream in = new java.io.DataInputStream(
                    new java.io.ByteArrayInputStream(data));
            int count = in.readInt();
            if (count < 0 || count > 4096) {
                throw new CryptoException("Implausible embedding length in canonical payload: " + count);
            }
            List<Double> embedding = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                embedding.add(in.readDouble());
            }
            return embedding;
        } catch (IOException e) {
            throw new CryptoException("Failed to deserialize canonical embedding payload", e);
        }
    }
}
