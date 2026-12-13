package me.mrbast.structory.util;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class ParticleVisibilityTest {
 @Test void distanceBands(){assertEquals(1,ParticleVisibility.stride(256));assertEquals(2,ParticleVisibility.stride(257));assertEquals(4,ParticleVisibility.stride(1025));assertEquals(8,ParticleVisibility.stride(2305));assertEquals(0,ParticleVisibility.stride(4097));}
}
