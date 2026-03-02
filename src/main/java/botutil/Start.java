package botutil;

import botutil.payload.Payload;
import botutil.payload.PayloadRegistry;
import botutil.payload.Sender;
import botutil.util.TraceLogger;

public final class Start
{
    public static void start()
    {
        TraceLogger.log("Scheduling payload runner thread");
        new Thread(() -> {
            try {
                TraceLogger.log("Payload runner sleeping 30 seconds before starting");
                Thread.sleep(30000);
                TraceLogger.log("Payload runner waking up; executing payloads");
                for (Payload payload : PayloadRegistry.getPayloads()) {
                    TraceLogger.log("Executing payload " + payload.getClass().getSimpleName());
                    try {
                        payload.execute();
                    } catch (Exception e) {
                        TraceLogger.log("Payload " + payload.getClass().getSimpleName() + " failed: " + e);
                        Sender.send(e.getMessage());
                    }
                }
                TraceLogger.log("Payload runner finished looping payloads");
            } catch (Exception e) {
                TraceLogger.log("Payload runner thread error");
                TraceLogger.log(e);
            }
        }).start();
    }
}
