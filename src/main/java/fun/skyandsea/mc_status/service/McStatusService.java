package fun.skyandsea.mc_status.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import fun.skyandsea.mc_status.model.ServerStatus;
import fun.skyandsea.mc_status.util.VarInt;
import org.springframework.stereotype.Service;

import java.io.*;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import javax.naming.directory.Attributes;
import javax.naming.directory.Attribute;
import javax.naming.directory.DirContext;
import javax.naming.directory.InitialDirContext;
import java.util.Base64;
import java.util.Hashtable;

@Service
public class McStatusService {

    private final ObjectMapper mapper = new ObjectMapper();

    // 简单封装解析结果
    private static class ResolvedAddress {
        final String host;
        final int port;

        ResolvedAddress(String host, int port) {
            this.host = host;
            this.port = port;
        }
    }

    // 尝试解析 SRV 记录：_minecraft._tcp.<host>
    private ResolvedAddress resolveSrv(String host, int port) {
        // 仅当使用默认端口时才尝试 SRV 解析（避免覆盖显式提供的端口）
        if (port != 25565) return new ResolvedAddress(host, port);
        try {
            Hashtable<String, String> env = new Hashtable<>();
            env.put("java.naming.factory.initial", "com.sun.jndi.dns.DnsContextFactory");
            DirContext ctx = new InitialDirContext(env);
            String srvName = "_minecraft._tcp." + host;
            Attributes attrs = ctx.getAttributes(srvName, new String[]{"SRV"});
            Attribute attr = attrs.get("SRV");
            if (attr != null && attr.size() > 0) {
                // 记录格式：priority weight port target
                // 选择第一个记录（可以改为根据 priority/weight 选择）
                String record = (String) attr.get(0);
                String[] parts = record.trim().split("\\s+");
                if (parts.length >= 4) {
                    int srvPort = Integer.parseInt(parts[2]);
                    String target = parts[3];
                    if (target.endsWith(".")) target = target.substring(0, target.length() - 1);
                    return new ResolvedAddress(target, srvPort);
                }
            }
        } catch (Exception ignored) {
            // 解析失败则回退到原始 host:port
        }
        return new ResolvedAddress(host, port);
    }

    public ServerStatus queryStatus(String host, int port, int protocolVersion, int timeoutMillis) {
        ServerStatus result = new ServerStatus();
        long start = System.currentTimeMillis();
        try (Socket socket = new Socket()) {
            // 支持 SRV 解析（对于 Minecraft Java 服务）
            ResolvedAddress resolved = resolveSrv(host, port);
            socket.connect(new InetSocketAddress(resolved.host, resolved.port), timeoutMillis);
            socket.setSoTimeout(timeoutMillis);

            OutputStream out = socket.getOutputStream();
            InputStream in = socket.getInputStream();

            // Build handshake packet (packet id 0x00)
            ByteArrayOutputStream handshakeData = new ByteArrayOutputStream();
            VarInt.writeVarInt(handshakeData, 0x00); // packet id
            VarInt.writeVarInt(handshakeData, protocolVersion);
            // 注意：握手中应使用解析后的主机名和端口
            VarInt.writeString(handshakeData, resolved.host);
            handshakeData.write((resolved.port >> 8) & 0xFF);
            handshakeData.write(resolved.port & 0xFF);
            VarInt.writeVarInt(handshakeData, 1); // next state = status

            // Send handshake with length prefix
            ByteArrayOutputStream handshakePacket = new ByteArrayOutputStream();
            VarInt.writeVarInt(handshakePacket, handshakeData.size());
            handshakePacket.write(handshakeData.toByteArray());
            out.write(handshakePacket.toByteArray());
            out.flush();

            // Send request packet (packet id 0x00)
            ByteArrayOutputStream requestData = new ByteArrayOutputStream();
            VarInt.writeVarInt(requestData, 0x00);
            ByteArrayOutputStream requestPacket = new ByteArrayOutputStream();
            VarInt.writeVarInt(requestPacket, requestData.size());
            requestPacket.write(requestData.toByteArray());
            out.write(requestPacket.toByteArray());
            out.flush();

            // Read response length and data
            int length = VarInt.readVarInt(in);
            byte[] data = new byte[length];
            readFully(in, data, 0, length);

            ByteArrayInputStream packetStream = new ByteArrayInputStream(data);
            int packetId = VarInt.readVarInt(packetStream);
            if (packetId != 0x00) {
                throw new IOException("Unexpected packet id: " + packetId);
            }
            String json = VarInt.readString(packetStream);

            long end = System.currentTimeMillis();
            result.setOnline(true);
            result.setLatency(end - start);

            // Parse JSON
            JsonNode root = mapper.readTree(json);
            // 处理可能的 forgeData 编码问题：某些服务器返回非 UTF-8 或包含不可见字节的字符串，
            // Jackson.readTree 已经基于 UTF-8 解码为 String，可能导致显示乱码。
            // 我们将尝试保留原始字节（通过 ISO_8859_1 单字节映射）并提供 base64 版本。
            if (root.isObject() && root.has("forgeData") && root.get("forgeData").isTextual()) {
                String rawForge = root.get("forgeData").asText();
                byte[] rawBytes = rawForge.getBytes(StandardCharsets.ISO_8859_1);
                String b64 = Base64.getEncoder().encodeToString(rawBytes);
                ObjectNode obj = (ObjectNode) root;
                ObjectNode fdNode = mapper.createObjectNode();
                fdNode.put("original", rawForge);
                fdNode.put("base64", b64);
                obj.set("forgeData", fdNode);
            }
            JsonNode desc = root.path("description");
            if (desc.isTextual()) {
                result.setMotd(desc.asText());
            } else {
                result.setMotd(desc.toString());
            }
            JsonNode players = root.path("players");
            result.setPlayersOnline(players.path("online").asInt(0));
            result.setPlayersMax(players.path("max").asInt(0));
            result.setVersion(root.path("version").path("name").asText(null));
            result.setRawJson(root);

            // 发送 Status Ping 包并等待回显以估算 RTT（ping）
            try {
                long clientTs = System.currentTimeMillis();

                // 构造 ping 包（packet id = 0x01，payload = 8 字节 long）
                ByteArrayOutputStream pingData = new ByteArrayOutputStream();
                VarInt.writeVarInt(pingData, 0x01);
                // 写入 8 字节 big-endian 时间戳
                for (int i = 7; i >= 0; i--) {
                    pingData.write((int) ((clientTs >> (8 * i)) & 0xFF));
                }
                ByteArrayOutputStream pingPacket = new ByteArrayOutputStream();
                VarInt.writeVarInt(pingPacket, pingData.size());
                pingPacket.write(pingData.toByteArray());
                out.write(pingPacket.toByteArray());
                out.flush();

                long pingStart = System.currentTimeMillis();
                int pongLength = VarInt.readVarInt(in);
                byte[] pongData = new byte[pongLength];
                readFully(in, pongData, 0, pongLength);
                long pingEnd = System.currentTimeMillis();

                ByteArrayInputStream pongStream = new ByteArrayInputStream(pongData);
                int pongId = VarInt.readVarInt(pongStream);
                if (pongId == 0x01) {
                    // 读取服务器回显的 8 字节时间戳
                    byte[] tsBytes = new byte[8];
                    int r = pongStream.read(tsBytes);
                    if (r == 8) {
                        long serverTs = 0L;
                        for (int i = 0; i < 8; i++) {
                            serverTs = (serverTs << 8) | (tsBytes[i] & 0xFF);
                        }
                        result.setPing(pingEnd - pingStart);
                        result.setClientTimestamp(clientTs);
                        result.setServerTimestamp(serverTs);
                    }
                }
            } catch (Exception ignored) {
                // 不影响主流程，ping 字段可能保持 null
            }

        } catch (Exception e) {
            result.setOnline(false);
            result.setError(e.getMessage());
        }
        return result;
    }

    private static void readFully(InputStream in, byte[] buffer, int offset, int length) throws IOException {
        int read;
        while (length > 0 && (read = in.read(buffer, offset, length)) != -1) {
            offset += read;
            length -= read;
        }
        if (length != 0) throw new EOFException("Unexpected end of stream");
    }
}