package demo.fanout;

import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;

import java.nio.charset.StandardCharsets;
import java.util.Scanner;

public class CtpMqttTest {
    static final String BROKER = "tcp://control.aut.utcluj.ro:11188";
    static final String STATE_TOPIC = "ssatr/vrajotis-iannis/tracker/state";

    public static void main(String[] args) throws Exception {
        try (MqttClient client = new MqttClient(
                BROKER, MqttClient.generateClientId(), new MemoryPersistence())) {
            client.connect();

            try {
                client.subscribe(STATE_TOPIC, 1, (topic, message) -> {
                    String state = new String(message.getPayload(), StandardCharsets.UTF_8);
                    System.out.println("Primit prin MQTT: " + state);
                });
                client.subscribe("ssatr/vrajotis-iannis/tracker/confirm", 1, (topic, message) -> {
                    String confirmation = new String(message.getPayload(), StandardCharsets.UTF_8);
                    System.out.println("Confirmare primită de la ESP32: " + confirmation);
                });
                System.out.println("Ascult pe " + STATE_TOPIC + ". Apasă Enter pentru oprire.");
                Scanner input = new Scanner(System.in);
                if (input.hasNextLine()) {
                    input.nextLine();
                }
            } finally {
                client.disconnect();
            }
        }
    }
}