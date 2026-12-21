package com.example.pingmod.client;

import java.nio.file.Files;
import java.nio.file.Path;

/** Run in separate Java processes with different -Xmx values. */
public final class MemorySliderCheck {
    private static void require(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        int maximum = (int) (Runtime.getRuntime().maxMemory() >> 20);
        int minimum = Math.min(2048, maximum);
        require(MemoryConfig.getMaximumMb() == maximum, "allocated maximum");
        require(MemoryConfig.sliderValue(-1) == minimum, "left edge");
        require(MemoryConfig.sliderValue(1) == maximum, "right edge");
        require(MemoryConfig.sliderValue(2) == maximum, "drag outside");
        require(MemoryConfig.sliderPosition(maximum) == 1, "handle at end");
        int previous = minimum;
        for (int i = 0; i <= 10000; i++) {
            int value = MemoryConfig.sliderValue(i / 10000.0);
            require(value >= previous && value <= maximum, "out of range or reversed");
            require(MemoryConfig.sliderValue(MemoryConfig.sliderPosition(value)) == value, "unstable stop");
            previous = value;
        }
        Path folder = Files.createTempDirectory("pingmod-heap-");
        Path settings = folder.resolve("pingmod-memory.properties");
        Path instructions = folder.resolve("pingmod-memory-arguments.txt");
        try {
            Files.writeString(settings, "target-gb=4000\nenabled=true\nadaptive-render-distance=true\n");
            MemoryConfig.loadDirectory(folder);
            require(MemoryConfig.getTargetMb() == maximum, "legacy oversized target");
            require(MemoryConfig.isAdaptiveRenderDistanceEnabled(), "preserve adaptive option");
            require(Files.readString(instructions).contains("-Xmx" + maximum + "M\n"), "launch instructions");
            MemoryConfig.setTargetMb(Integer.MIN_VALUE);
            require(MemoryConfig.getTargetMb() == minimum, "lower clamp");
            MemoryConfig.setTargetMb(Integer.MAX_VALUE);
            require(MemoryConfig.getTargetMb() == maximum, "upper clamp");
            int middle = MemoryConfig.sliderValue(0.57);
            MemoryConfig.setTargetMb(middle);
            MemoryConfig.loadDirectory(folder);
            require(MemoryConfig.getTargetMb() == middle, "saved value");
            MemoryConfig.setEnabled(false);
            require(!Files.readString(instructions).contains("-Xmx"), "disabled");
            System.out.println("PASS " + MemoryConfig.targetLabel(maximum) + ", drag and reload");
        } finally {
            Files.deleteIfExists(settings);
            Files.deleteIfExists(instructions);
            Files.deleteIfExists(folder);
        }
    }
}
