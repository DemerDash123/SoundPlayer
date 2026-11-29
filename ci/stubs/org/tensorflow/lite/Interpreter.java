package org.tensorflow.lite;

/** Compile-only stub for the Gradle-free build.sh (the real class comes from the tensorflow-lite AAR). */
public final class Interpreter implements AutoCloseable {
    public static class Options {
        public Options setNumThreads(int n) {
            throw new UnsupportedOperationException();
        }
    }

    public Interpreter(java.nio.ByteBuffer model, Options options) {
        throw new UnsupportedOperationException();
    }

    public Tensor getInputTensor(int i) {
        throw new UnsupportedOperationException();
    }

    public Tensor getOutputTensor(int i) {
        throw new UnsupportedOperationException();
    }

    public int getOutputTensorCount() {
        throw new UnsupportedOperationException();
    }

    public void resizeInput(int i, int[] dims) {
        throw new UnsupportedOperationException();
    }

    public void allocateTensors() {
        throw new UnsupportedOperationException();
    }

    public void runForMultipleInputsOutputs(Object[] inputs, java.util.Map<Integer, Object> outputs) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void close() {
    }
}
