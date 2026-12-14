package me.mrbast.structory.util;

import me.mrbast.platform.scheduler.PlatformTask;
import org.bukkit.Location;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Shared due queue. A single global clock dispatches only due work, grouped by
 * owning chunk. No Bukkit world/entity access on the global clock. Folia region
 * callbacks do not overlap for the same job; missed cycles are not replayed.
 */
public final class RegionTickEngine {
    private static final Object LOCK=new Object();
    private static final NavigableSet<Job> DUE=new TreeSet<>(Comparator
            .comparingLong((Job j)->j.due).thenComparingLong(j->j.id));
    private static final Set<Job> LIVE=new HashSet<>();
    private static final class Dispatch {
        final Job job;
        final long token;
        Dispatch(Job job, long token) { this.job = job; this.token = token; }
    }
    private static final AtomicLong IDS=new AtomicLong(), EXECUTED=new AtomicLong(), SKIPPED=new AtomicLong();
    private static long tick;
    private static PlatformTask driver;
    private RegionTickEngine(){}
    public static PlatformTask repeat(Location location,Runnable action,long delay,long period){
        Objects.requireNonNull(location);Objects.requireNonNull(location.getWorld());Objects.requireNonNull(action);
        if(delay<0||period<1)throw new IllegalArgumentException("Invalid interval");
        synchronized(LOCK){
            Job j=new Job(location.clone(),action,tick+Math.max(1,delay),period);
            DUE.add(j);LIVE.add(j);
            try{if(driver==null||driver.isCancelled())driver=SchedulerUtil.globalRepeating(RegionTickEngine::advance,1,1);}
            catch(RuntimeException e){DUE.remove(j);LIVE.remove(j);throw e;}
            return j;
        }
    }
    private static void advance(){
        Map<SpatialIndex.ChunkKey,List<Dispatch>> groups=new HashMap<>();
        synchronized(LOCK){
            tick++;
            while(!DUE.isEmpty()&&DUE.first().due<=tick){
                Job job=DUE.pollFirst();
                if(job.cancelled)continue;
                job.due=tick+job.period;DUE.add(job);
                // A region callback can retire without running (world unload).
                // Expire only queued work, never a callback already executing.
                if(job.running||(job.pending&&tick-job.queuedAt<200)){SKIPPED.incrementAndGet();continue;}
                job.pending=true;job.queuedAt=tick;
                groups.computeIfAbsent(job.chunk,k->new ArrayList<>()).add(new Dispatch(job,++job.token));
            }
        }
        groups.values().forEach(dispatches->{
            try{SchedulerUtil.region(dispatches.get(0).job.location,()->{
                for(Dispatch dispatch:dispatches){
                    Job j=dispatch.job;
                    synchronized(LOCK){
                        if(j.cancelled||j.token!=dispatch.token||!j.pending)continue;
                        j.pending=false;j.running=true;
                    }
                    try{j.action.run();EXECUTED.incrementAndGet();}
                    catch(RuntimeException error){
                        java.util.logging.Logger.getLogger("Structory").log(java.util.logging.Level.WARNING,"Shared region task failed",error);
                        j.cancel();
                    }finally{synchronized(LOCK){j.running=false;}}
                }
            });}catch(RuntimeException rejected){
                synchronized(LOCK){for(Dispatch dispatch:dispatches)if(dispatch.job.token==dispatch.token){dispatch.job.pending=false;SKIPPED.incrementAndGet();}}
            }
        });
    }

    /** Move a sleeping job's next check forward. Does not replay missed ticks. */
    public static void wake(PlatformTask task){
        if (!(task instanceof Job)) return;
        Job j = (Job) task;
        synchronized(LOCK){
            if(j.cancelled)return;
            DUE.remove(j);j.due=Math.min(j.due,tick+1);DUE.add(j);
        }
    }

    /** Back off a job while idle; notifications can wake it sooner. */
    public static void backoff(PlatformTask task,long ticks){
        if (!(task instanceof Job)) return;
        Job j = (Job) task;
        synchronized(LOCK){
            if(j.cancelled)return;
            DUE.remove(j);j.due=Math.max(j.due,tick+Math.max(1,ticks));DUE.add(j);
        }
    }
    public static void clear(){
        synchronized(LOCK){
            for(Job j:LIVE)j.cancelled=true;
            LIVE.clear();DUE.clear();if(driver!=null)driver.cancel();driver=null;tick=0;
        }
    }
    public static int jobs(){synchronized(LOCK){return LIVE.size();}}
    public static long executions(){return EXECUTED.get();}
    public static long skipped(){return SKIPPED.get();}
    private static final class Job implements PlatformTask {
        final long id=IDS.incrementAndGet(),period;
        final Location location;final SpatialIndex.ChunkKey chunk;final Runnable action;
        long due,queuedAt,token;boolean pending,running;volatile boolean cancelled;
        Job(Location location,Runnable action,long due,long period){
            this.location=location;this.chunk=SpatialIndex.ChunkKey.of(location);
            this.action=action;this.due=due;this.period=period;
        }
        @Override public boolean isCancelled(){return cancelled;}
        @Override public void cancel(){
            synchronized(LOCK){
                if(cancelled)return;cancelled=true;DUE.remove(this);LIVE.remove(this);
                if(LIVE.isEmpty()&&driver!=null){driver.cancel();driver=null;}
            }
        }
    }
}

