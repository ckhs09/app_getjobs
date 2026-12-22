package com.getjobs.mobile;
import org.junit.Test;
import static org.junit.Assert.*;
public class AiRequestGateTest {
 @Test public void editsInvalidateOldResponse() { AiRequestGate g=new AiRequestGate(); long t=g.begin(); g.invalidate(); assertFalse(g.current(t)); }
 @Test public void newerRequestRejectsOlderResponse() { AiRequestGate g=new AiRequestGate(); long old=g.begin(), next=g.begin(); assertFalse(g.current(old)); assertTrue(g.current(next)); }
 @Test public void channelsAreIndependent() { AiRequestGate main=new AiRequestGate(), backup=new AiRequestGate(); long a=main.begin(),b=backup.begin(); main.invalidate(); assertFalse(main.current(a)); assertTrue(backup.current(b)); }
}
