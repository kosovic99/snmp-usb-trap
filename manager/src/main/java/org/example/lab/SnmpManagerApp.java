package org.example.lab;

import org.snmp4j.*;
import org.snmp4j.event.ResponseEvent;
import org.snmp4j.mp.SnmpConstants;
import org.snmp4j.smi.*;
import org.snmp4j.transport.DefaultUdpTransportMapping;
import org.snmp4j.util.*;

import java.io.IOException;
import java.util.List;

public class SnmpManagerApp implements CommandResponder {

    private static final String AGENT_ADDR = "udp:snmp-agent/161";
    private static final String COMMUNITY  = "public";
    private static final int TRAP_PORT = 1162;

    public static void main(String[] args) throws Exception {
        SnmpManagerApp app = new SnmpManagerApp();
        app.startTrapReceiver();
        app.pollLoop();
    }

    // --- TRAP receiver (listens on UDP/1162) ---
    private void startTrapReceiver() throws IOException {
        TransportMapping<UdpAddress> transport =
                new DefaultUdpTransportMapping(new UdpAddress("0.0.0.0/" + TRAP_PORT));

        Snmp snmp = new Snmp(transport);
        snmp.addCommandResponder(this);
        transport.listen();

        System.out.println(" Trap receiver listening on udp:0.0.0.0/" + TRAP_PORT);
    }

    private static final OID USB_TRAP_OID = new OID("1.3.6.1.4.1.53864.0.1");
    private static final OID VB_ACTION    = new OID("1.3.6.1.4.1.53864.1.1.0");
    private static final OID VB_TARGET    = new OID("1.3.6.1.4.1.53864.1.2.0");
    private static final OID VB_TIME      = new OID("1.3.6.1.4.1.53864.1.3.0");
    private static final OID SNMP_TRAP_OID = new OID("1.3.6.1.6.3.1.1.4.1.0");

    @Override
    public void processPdu(CommandResponderEvent event) {
        PDU pdu = event.getPDU();
        if (pdu == null) return;

        OID trapOid = null;
        String action = null, target = null, time = null;

        for (VariableBinding vb : pdu.getVariableBindings()) {
            if (vb.getOid().equals(SNMP_TRAP_OID)) trapOid = (OID) vb.getVariable();
            if (vb.getOid().equals(VB_ACTION)) action = vb.getVariable().toString();
            if (vb.getOid().equals(VB_TARGET)) target = vb.getVariable().toString();
            if (vb.getOid().equals(VB_TIME))   time   = vb.getVariable().toString();
        }

        if (USB_TRAP_OID.equals(trapOid)) {
            System.out.println("\n USB EVENT: " + action + " | " + target + " | " + time);
            return;
        }

        // fallback: raw print
        System.out.println("\n TRAP received from: " + event.getPeerAddress());
        for (VariableBinding vb : pdu.getVariableBindings()) {
            System.out.println("  " + vb.getOid() + " = " + vb.getVariable());
        }
    }

    // --- Polling loop (GET + WALK) ---
    private void pollLoop() throws Exception {
        TransportMapping<UdpAddress> transport = new DefaultUdpTransportMapping();
        Snmp snmp = new Snmp(transport);
        transport.listen();

        Target<UdpAddress> target = mkTarget();

        while (true) {
            System.out.println("\n--- POLL ---");

            // GET sysDescr.0
            String sysDescr = snmpGet(snmp, target, "1.3.6.1.2.1.1.1.0");
            System.out.println("sysDescr.0 = " + sysDescr);

            // WALK prTable columns (UCD-SNMP-MIB)
            // prNames      = 1.3.6.1.4.1.2021.2.1.2
            // prCount      = 1.3.6.1.4.1.2021.2.1.5
            // prErrorFlag  = 1.3.6.1.4.1.2021.2.1.100
            // prErrMessage = 1.3.6.1.4.1.2021.2.1.101

            System.out.println("\nProcess table (prTable):");
            walkPrint(snmp, target, "1.3.6.1.4.1.2021.2.1.2");   // names
            walkPrint(snmp, target, "1.3.6.1.4.1.2021.2.1.5");   // count
            walkPrint(snmp, target, "1.3.6.1.4.1.2021.2.1.100"); // error flag
            walkPrint(snmp, target, "1.3.6.1.4.1.2021.2.1.101"); // error msg

            // extOutput = 1.3.6.1.4.1.2021.8.1.101
            System.out.println("\nExtensible scripts (extTable extOutput):");
            walkPrint(snmp, target, "1.3.6.1.4.1.2021.8.1.101");

           // Thread.sleep(10_000);
        }
    }

    private Target<UdpAddress> mkTarget() {
        CommunityTarget<UdpAddress> target = new CommunityTarget<>();
        target.setCommunity(new OctetString(COMMUNITY));
        target.setAddress((UdpAddress) GenericAddress.parse(AGENT_ADDR));
        target.setRetries(1);
        target.setTimeout(1500);
        target.setVersion(SnmpConstants.version2c);
        return target;
    }

    private String snmpGet(Snmp snmp, Target<UdpAddress> target, String oid) throws IOException {
        PDU pdu = new PDU();
        pdu.add(new VariableBinding(new OID(oid)));
        pdu.setType(PDU.GET);

        ResponseEvent<?> res = snmp.send(pdu, target);
        if (res == null || res.getResponse() == null) return "<no response>";
        VariableBinding vb = res.getResponse().get(0);
        return vb.getVariable().toString();
    }

    private void walkPrint(Snmp snmp, Target<UdpAddress> target, String rootOid) {
        TreeUtils treeUtils = new TreeUtils(snmp, new DefaultPDUFactory());
        try {
            List<TreeEvent> events = treeUtils.getSubtree(target, new OID(rootOid));
            for (TreeEvent ev : events) {
                if (ev.isError()) {
                    System.out.println("  WALK error: " + ev.getErrorMessage());
                    continue;
                }
                VariableBinding[] vbs = ev.getVariableBindings();
                if (vbs == null) continue;
                for (VariableBinding vb : vbs) {
                    System.out.println("  " + vb.getOid() + " = " + vb.getVariable());
                }
            }
        } catch (Exception e) {
            System.out.println("  WALK exception: " + e.getMessage());
        }
    }
}