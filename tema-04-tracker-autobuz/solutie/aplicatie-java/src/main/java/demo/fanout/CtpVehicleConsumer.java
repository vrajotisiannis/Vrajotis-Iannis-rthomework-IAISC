package demo.fanout;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;
import com.rabbitmq.client.DeliverCallback;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import java.nio.charset.StandardCharsets;
import java.util.Scanner;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;

public class CtpVehicleConsumer {
    private static final String EXCHANGE_NAME = "cluj.vehicles";
    private static final long MAX_POSITION_AGE_SECONDS = 90;

    private record VehiclePosition(String label, long meters, Instant reportedAt) {
    }
    public static void follow(int routeId, String tripId, double stopLat, double stopLon,
                              Scanner input) throws Exception {
        String queueName = "queue-1711-Vrajotis-Iannis-ctp";

        ConnectionFactory factory = new ConnectionFactory();
        factory.setHost("control.aut.utcluj.ro");
        factory.setPort(11156);
        factory.setUsername("student");
        String rabbitPassword = System.getenv("RABBITMQ_PASSWORD");
        if (rabbitPassword == null || rabbitPassword.isBlank()) {
            throw new IllegalStateException("Lipsește RABBITMQ_PASSWORD din configurația de rulare.");
        }
        factory.setPassword(rabbitPassword);

        ObjectMapper mapper = new ObjectMapper();
        Map<Integer, VehiclePosition> latestPositions = new HashMap<>();

        try (Connection connection = factory.newConnection();
             Channel channel = connection.createChannel();
             MqttClient mqtt = new MqttClient(
                     CtpMqttTest.BROKER, MqttClient.generateClientId(), new MemoryPersistence())) {

            mqtt.setTimeToWait(5000);
            mqtt.connect();
            mqtt.subscribe("ssatr/vrajotis-iannis/tracker/confirm", 1, (topic, message) -> {
                String confirmation = new String(message.getPayload(), StandardCharsets.UTF_8);

                if ("URCAT".equals(confirmation)) {
                    System.out.println("Confirmare primită de la ESP32: URCAT");
                }
            });
            channel.exchangeDeclare(EXCHANGE_NAME, "fanout");
            channel.queueDeclare(queueName, false, true, true, null);
            channel.queueBind(queueName, EXCHANGE_NAME, "");

            DeliverCallback deliverCallback = (consumerTag, delivery) -> {
                JsonNode vehicle = mapper.readTree(delivery.getBody());

                if (vehicle.path("route_id").asInt(-1) != routeId
                        || !tripId.equals(vehicle.path("trip_id").asText())) {
                    return;
                }

                JsonNode vehicleLat = vehicle.path("lat");
                JsonNode vehicleLon = vehicle.path("lon");

                if (!vehicleLat.isNumber() || !vehicleLon.isNumber()) {
                    return;
                }

                int vehicleId = vehicle.path("id").asInt(-1);
                if (vehicleId < 0) {
                    return;
                }

                Instant reportedAt;
                try {
                    reportedAt = Instant.parse(vehicle.path("timestamp").asText());
                } catch (DateTimeParseException e) {
                    return;
                }

                Instant cutoff = Instant.now().minusSeconds(MAX_POSITION_AGE_SECONDS);
                latestPositions.values().removeIf(position -> position.reportedAt().isBefore(cutoff));

                VehiclePosition previous = latestPositions.get(vehicleId);
                if (!reportedAt.isBefore(cutoff)
                        && (previous == null || reportedAt.isAfter(previous.reportedAt()))) {
                    long meters = Math.round(distanceMeters(
                            vehicleLat.asDouble(), vehicleLon.asDouble(), stopLat, stopLon));

                    latestPositions.put(vehicleId, new VehiclePosition(
                            vehicle.path("label").asText(), meters, reportedAt));
                }

                VehiclePosition nearest = latestPositions.values().stream()
                        .min(Comparator.comparingLong(VehiclePosition::meters))
                        .orElse(null);

                if (nearest == null) {
                    System.out.println("Aștept o poziție recentă pentru sensul ales.");
                    return;
                }

                String state;
                if (nearest.meters() <= 100) {
                    state = "LA_STATIE";
                } else if (nearest.meters() <= 500) {
                    state = "APROAPE";
                } else {
                    state = "DEPARTE";
                }

                System.out.println("Cel mai apropiat: vehicul " + nearest.label()
                        + " | distanță până la stație: " + nearest.meters() + " m"
                        + " | stare: " + state);
                try {
                    mqtt.publish(CtpMqttTest.STATE_TOPIC, state.getBytes(StandardCharsets.UTF_8), 1, false);
                } catch (MqttException e) {
                    System.err.println("Publicarea MQTT a eșuat: " + e.getMessage());
                }
            };

            try {
                channel.basicConsume(queueName, true, deliverCallback, consumerTag -> { });

                System.out.println("Urmăresc route_id=" + routeId + ", trip_id=" + tripId);
                System.out.println("Apasă Enter pentru a reveni la meniul de sensuri.");
                if (input.hasNextLine()) {
                    input.nextLine();
                }
            } finally {
                mqtt.disconnect();
            }
        }
    }

    private static double distanceMeters(double lat1, double lon1, double lat2, double lon2) {
        double latDifference = Math.toRadians(lat2 - lat1);
        double lonDifference = Math.toRadians(lon2 - lon1);

        double sinHalfLat = Math.sin(latDifference / 2);
        double sinHalfLon = Math.sin(lonDifference / 2);
        double a = sinHalfLat * sinHalfLat
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * sinHalfLon * sinHalfLon;

        return 2 * 6_371_000 * Math.asin(Math.sqrt(Math.min(1.0, a)));
    }
}