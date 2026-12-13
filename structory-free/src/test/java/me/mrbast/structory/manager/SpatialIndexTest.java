package me.mrbast.structory.manager;
import me.mrbast.structory.util.SpatialIndex;
import org.bukkit.Location;
import org.bukkit.World;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class SpatialIndexTest {
 @Test void worldIsolationReindexAndReverseRemoval(){
  World a=mock(World.class),b=mock(World.class);when(a.getUID()).thenReturn(UUID.randomUUID());when(b.getUID()).thenReturn(UUID.randomUUID());
  SpatialIndex<String,String> index=new SpatialIndex<>();
  Location x=new Location(a,-1,64,-17),y=new Location(b,-1,64,-17);
  index.put("a","template",x,x);index.put("b","template",y,y);
  assertEquals(2,index.template("template").size());assertEquals(java.util.Set.of("a"),index.block(x));
  assertEquals(java.util.List.of("b"),index.nearby(y,2));
  Location moved=new Location(a,100,64,100);index.put("a","new",moved,moved);
  assertTrue(index.block(x).isEmpty());assertEquals(1,index.template("template").size());assertEquals(java.util.Set.of("a"),index.block(moved));
  index.remove("a");assertEquals(1,index.chunkCount());index.clear();assertEquals(0,index.size());
 }
 @Test void tenThousandInstancesHaveLocalCandidateSets(){
  World world=mock(World.class);when(world.getUID()).thenReturn(UUID.randomUUID());
  SpatialIndex<Integer,String> index=new SpatialIndex<>();
  for(int i=0;i<10000;i++){Location l=new Location(world,i*32,64,0);index.put(i,"template",l,l);}
  assertEquals(10000,index.size());assertEquals(java.util.List.of(9000),index.nearby(new Location(world,9000*32,64,0),2));
 }
}
