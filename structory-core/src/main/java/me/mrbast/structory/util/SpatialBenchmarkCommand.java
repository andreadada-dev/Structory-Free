package me.mrbast.structory.util;

import org.bukkit.command.*;
import org.bukkit.entity.Player;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Bounded, read-only microbenchmark. Does not spawn structures or mutate worlds. */
public final class SpatialBenchmarkCommand implements CommandExecutor {
    private static final AtomicBoolean RUNNING=new AtomicBoolean();
    @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args){
        if(!RUNNING.compareAndSet(false,true)){sender.sendMessage("Structory benchmark already running");return true;}
        sender.sendMessage("Structory synthetic index benchmark: 10,000 entries, no world changes");
        try{SchedulerUtil.async(()->{
            try{
                String result=measure();
                Runnable reply=()->sender.sendMessage(result);
                if(sender instanceof Player)SchedulerUtil.entity((Player) sender,reply);else SchedulerUtil.global(reply);
            }finally{RUNNING.set(false);}
        });}catch(RuntimeException failure){RUNNING.set(false);sender.sendMessage("Benchmark scheduler unavailable");}
        return true;
    }
    static String measure(){
        final int count=10000,queries=20000;
        UUID world=new UUID(0,1);
        SpatialIndex<Integer,Integer> index=new SpatialIndex<>();
        long start=System.nanoTime();
        for(int i=0;i<count;i++)index.put(i,i%100,new SpatialIndex.BlockKey(world,i*32,64,0),new SpatialIndex.ChunkKey(world,i*2,0));
        long built=System.nanoTime()-start;
        long[] times=new long[queries];int found=0;
        for(int i=0;i<queries;i++){
            int n=(i*7919)%count;long before=System.nanoTime();
            found+=index.block(new SpatialIndex.BlockKey(world,n*32,64,0)).size();times[i]=System.nanoTime()-before;
        }
        Arrays.sort(times);start=System.nanoTime();
        for(int i=0;i<count;i++)index.remove(i);
        long removed=System.nanoTime()-start;
        if(found!=queries||index.size()!=0)throw new IllegalStateException("Index benchmark invariant failed");
        return String.format(Locale.ROOT,"Structory synthetic index: build %.2f ms, lookup p50/p95/p99 %.2f/%.2f/%.2f us, removal %.2f ms; %d/%d hits. Not server MSPT.",
                built/1e6,times[queries/2]/1e3,times[(int)(queries*.95)]/1e3,times[(int)(queries*.99)]/1e3,removed/1e6,found,queries);
    }
}
