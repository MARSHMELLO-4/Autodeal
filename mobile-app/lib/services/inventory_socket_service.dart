import 'dart:async';
import 'dart:convert';

import 'package:stomp_dart_client/stomp_dart_client.dart';

typedef InventoryEventHandler = void Function(String type, int? id);

class InventorySocketService {
  InventorySocketService({required this.baseUrl});

  final String baseUrl;
  StompClient? _client;

  void connect(InventoryEventHandler onEvent) {
    final wsUrl = _toWsUrl(baseUrl);
    _client = StompClient(
      config: StompConfig(
        url: wsUrl,
        onConnect: (frame) {
          _client?.subscribe(
            destination: '/topic/inventory',
            callback: (message) {
              final body = message.body;
              if (body == null || body.isEmpty) return;
              try {
                final decoded = jsonDecode(body);
                if (decoded is! Map) return;
                final type = decoded['type']?.toString() ?? '';
                final idRaw = decoded['id'];
                final id = idRaw is int ? idRaw : int.tryParse('$idRaw');
                onEvent(type, id);
              } catch (_) {
                // ignore malformed payloads
              }
            },
          );
        },
        onWebSocketError: (_) {},
        onStompError: (_) {},
        reconnectDelay: const Duration(seconds: 5),
      ),
    );
    _client?.activate();
  }

  void disconnect() {
    _client?.deactivate();
    _client = null;
  }

  String _toWsUrl(String httpBase) {
    final uri = Uri.parse(httpBase);
    final scheme = uri.scheme == 'https' ? 'wss' : 'ws';
    return uri.replace(scheme: scheme, path: '/ws', query: '', fragment: '').toString();
  }
}