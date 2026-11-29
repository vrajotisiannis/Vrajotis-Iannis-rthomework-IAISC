package demo.fanout;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import javax.swing.JPasswordField;
import javax.swing.JOptionPane;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

public class CtpLinesTest {
    public static void main(String[] args) throws Exception {
        JPasswordField keyField = new JPasswordField(24);
        int choice = JOptionPane.showConfirmDialog(
                null, keyField, "Introdu cheia API CTP",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);

        if (choice != JOptionPane.OK_OPTION) {
            return;
        }

        String apiKey = new String(keyField.getPassword()).trim();
        if (apiKey.isEmpty()) {
            System.out.println("Cheia API lipsește.");
            return;
        }

        HttpClient client = HttpClient.newHttpClient();
        ObjectMapper mapper = new ObjectMapper();
        java.util.Scanner input = new java.util.Scanner(System.in);

        HttpResponse<String> linesResponse = getCtp(client, apiKey, "/lines");
        System.out.println("Lista liniilor: HTTP " + linesResponse.statusCode());
        if (linesResponse.statusCode() != 200) {
            return;
        }

        JsonNode lines = mapper.readTree(linesResponse.body()).path("lines");
        if (lines.isEmpty()) {
            System.out.println("Lista de linii este goală.");
            return;
        }

        while (true) {
            System.out.println();
            for (JsonNode line : lines) {
                System.out.println(line.path("line").asText()
                        + " — " + line.path("name").asText());
            }

            System.out.print("Scrie linia (de exemplu 35, 32B sau M28): ");
            if (!input.hasNextLine()) {
                return;
            }

            String lineCode = input.nextLine().trim();
            java.util.List<JsonNode> matches = new java.util.ArrayList<>();

            for (JsonNode line : lines) {
                if (lineCode.equalsIgnoreCase(line.path("line").asText())) {
                    matches.add(line);
                }
            }

            if (matches.isEmpty()) {
                System.out.println("Linia " + lineCode + " nu a fost găsită.");
                continue;
            }

            JsonNode selectedLine = matches.get(0);
            if (matches.size() > 1) {
                System.out.println("Am găsit mai multe trasee cu indicativul " + lineCode + ".");
                for (int i = 0; i < matches.size(); i++) {
                    System.out.println((i + 1) + ". " + matches.get(i).path("name").asText());
                }

                System.out.print("Alege traseul: ");
                if (!input.hasNextLine()) {
                    return;
                }

                int matchChoice;
                try {
                    matchChoice = Integer.parseInt(input.nextLine().trim());
                } catch (NumberFormatException e) {
                    System.out.println("Introdu un număr din lista de trasee.");
                    continue;
                }

                if (matchChoice < 1 || matchChoice > matches.size()) {
                    System.out.println("Numărul traseului este invalid.");
                    continue;
                }

                selectedLine = matches.get(matchChoice - 1);
            }

            int routeId = selectedLine.path("route_id").asInt();
            HttpResponse<String> routeResponse = getCtp(client, apiKey, "/line?route_id=" + routeId);
            System.out.println("Detaliile liniei: HTTP " + routeResponse.statusCode());

            if (routeResponse.statusCode() == 200) {
                printStops(routeResponse.body(), input);
            }
        }
    }
    static HttpResponse<String> getCtp(HttpClient client, String apiKey, String path)
            throws java.io.IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("https://control.aut.utcluj.ro/publictransport/api" + path))
                .header("X-API-Key", apiKey)
                .GET()
                .build();

        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }
    static void printStops(String json, java.util.Scanner input) throws Exception {
        JsonNode route = new ObjectMapper().readTree(json);
        JsonNode directions = route.path("directions");

        while (true) {
            System.out.println();
            System.out.println("Linia " + route.path("line").asText());

            for (int i = 0; i < directions.size(); i++) {
                JsonNode direction = directions.get(i);
                System.out.println((i + 1) + ". Spre " + direction.path("headsign").asText());
            }

            System.out.println("0. Înapoi la lista de linii");
            System.out.print("Alege numărul sensului: ");
            if (!input.hasNextLine()) {
                return;
            }

            int choice;
            try {
                choice = Integer.parseInt(input.nextLine().trim());
            } catch (NumberFormatException e) {
                System.out.println("Introdu un număr.");
                continue;
            }
            if (choice == 0) {
                return;
            }
            if (choice < 1 || choice > directions.size()) {
                System.out.println("Numărul sensului este invalid.");
                continue;
            }

            JsonNode direction = directions.get(choice - 1);
            System.out.println("Stații spre " + direction.path("headsign").asText());

            JsonNode stops = direction.path("stops");
            for (int i = 0; i < stops.size(); i++) {
                JsonNode stop = stops.get(i);
                System.out.println("  " + (i + 1) + ". " + stop.path("name").asText());
            }

            System.out.print("Alege numărul stației: ");
            if (!input.hasNextLine()) {
                return;
            }

            int stopChoice;
            try {
                stopChoice = Integer.parseInt(input.nextLine().trim());
            } catch (NumberFormatException e) {
                System.out.println("Introdu un număr.");
                continue;
            }

            if (stopChoice < 1 || stopChoice > stops.size()) {
                System.out.println("Numărul stației este invalid.");
                continue;
            }

            JsonNode selectedStop = stops.get(stopChoice - 1);
            System.out.println("Stația aleasă: " + selectedStop.path("name").asText());
            System.out.println("Latitudine: " + selectedStop.path("lat").asDouble());
            System.out.println("Longitudine: " + selectedStop.path("lon").asDouble());
            int selectedRouteId = route.path("route_id").asInt();
            String selectedTripId = direction.path("trip_id").asText();

            if (selectedTripId.isBlank()) {
                System.out.println("Sensul ales nu are un trip_id.");
                continue;
            }

            double stopLat = selectedStop.path("lat").asDouble();
            double stopLon = selectedStop.path("lon").asDouble();
            CtpVehicleConsumer.follow(selectedRouteId, selectedTripId, stopLat, stopLon, input);
        }
    }
}