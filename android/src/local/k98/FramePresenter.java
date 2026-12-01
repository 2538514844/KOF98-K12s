package local.k98;

import java.util.function.Consumer;

/** A stalled Android surface must not stop the Bluetooth input clock. */
final class FramePresenter implements Runnable,AutoCloseable {
    interface Renderer {void draw(Frame frame);}
    static final class Frame {
        int[] pixels=new int[0];
        int width,height,keys,number;
        float x,y;
        long pollId,queuedNs;
    }
    private final Frame[] buffers={new Frame(),new Frame()};
    private final Renderer renderer;
    private final Consumer<RuntimeException> failure;
    private Frame pending,drawing;
    private boolean closed;
    FramePresenter(Renderer renderer,Consumer<RuntimeException> failure){this.renderer=renderer;this.failure=failure;}
    synchronized void offer(int[] pixels,int width,int height,int keys,float x,float y,int number,long pollId){
        if(closed)return;
        if(width<=0||height<=0||width>640||height>512||width*height>pixels.length)throw new IllegalArgumentException("frame size");
        Frame next=pending!=null?pending:buffers[0]!=drawing?buffers[0]:buffers[1];
        int count=width*height;
        if(next.pixels.length!=count)next.pixels=new int[count];
        System.arraycopy(pixels,0,next.pixels,0,count);
        next.width=width;next.height=height;next.keys=keys;next.x=x;next.y=y;
        next.number=number;next.pollId=pollId;next.queuedNs=System.nanoTime();
        pending=next;notifyAll();
    }
    synchronized void clear(){pending=null;}
    @Override public synchronized void close(){closed=true;pending=null;notifyAll();}
    @Override public void run(){
        try{
            while(true){
                Frame frame;
                synchronized(this){
                    while(!closed&&pending==null)wait();
                    if(closed)return;
                    frame=drawing=pending;pending=null;
                }
                // Never hold the mailbox while Android waits for a display buffer.
                try{renderer.draw(frame);}finally{synchronized(this){drawing=null;}}
            }
        }catch(InterruptedException ex){Thread.currentThread().interrupt();}
        catch(RuntimeException ex){failure.accept(ex);}
        finally{close();}
    }
}
