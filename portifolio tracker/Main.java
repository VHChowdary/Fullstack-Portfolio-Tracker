import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpExchange;

public class Main {
    public static void main(String[] args) throws Exception {
        // 1. Upgrade the app to a Web Server running on port 8080
        HttpServer server = HttpServer.create(new InetSocketAddress(8080), 0);
        server.createContext("/api/portfolio", new PortfolioHandler());
        server.setExecutor(null);
        server.start();
        
        System.out.println("SUCCESS! Backend Server is running.");
        System.out.println("Listening for the frontend on: http://localhost:8080/api/portfolio");
    }

    // 2. This code runs every time your HTML page asks for data
    static class PortfolioHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange t) {
            try {
                // Allow the browser to securely read this data (CORS)
                t.getResponseHeaders().add("Access-Control-Allow-Origin", "*");

                // Fetch Live Price via API
                HttpClient client = HttpClient.newHttpClient();
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create("https://api.exchangerate-api.com/v4/latest/USD"))
                        .build();
                HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
                String rawJson = response.body();
                String target = "\"INR\":";
                int start = rawJson.indexOf(target) + target.length();
                int end = rawJson.indexOf(",", start);
                double liveInrPrice = Double.parseDouble(rawJson.substring(start, end));

                // Connect to Database
                String url = "jdbc:mysql://localhost:3306/portifolio_tracker"; // UPDATE THIS!
                String user = "root";
                String password = "";
                Connection conn = DriverManager.getConnection(url, user, password);

                String sql = "SELECT * FROM holdings";
                PreparedStatement stmt = conn.prepareStatement(sql);
                ResultSet rs = stmt.executeQuery();

                // 3. Package the data into a JSON string for the browser
                double totalProfit = 0.0;
                String holdingsJson = "[";
                boolean first = true;

                while (rs.next()) {
                    if (!first) holdingsJson += ",";
                    first = false;

                    String asset = rs.getString("asset_ticker");
                    int quantity = rs.getInt("quantity");
                    double buyPrice = rs.getDouble("buy_price"); // UPDATE THIS IF NEEDED!
                    double currentProfit = (liveInrPrice - buyPrice) * quantity;
                    totalProfit += currentProfit;

                    holdingsJson += String.format(
                        "{\"asset\":\"%s\", \"quantity\":%d, \"buyPrice\":%.2f, \"livePrice\":%.2f, \"profit\":%.2f}",
                        asset, quantity, buyPrice, liveInrPrice, currentProfit
                    );
                }
                holdingsJson += "]";
                conn.close();

                String finalJson = String.format("{\"totalProfit\": %.2f, \"holdings\": %s}", totalProfit, holdingsJson);

                // Send the data to the HTML page
                t.sendResponseHeaders(200, finalJson.length());
                OutputStream os = t.getResponseBody();
                os.write(finalJson.getBytes());
                os.close();

            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }
}