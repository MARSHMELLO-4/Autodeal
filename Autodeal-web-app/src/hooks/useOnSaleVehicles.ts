import { useCallback, useEffect, useState } from "react";
import { getOnSaleVehicles } from "../api/api-client";
import { connectInventoryWebSocket } from "../api/websockets/connect-ws";
import type { VehicleModel } from "../models/vehicleModel";

export function useOnSaleVehicles() {
  const [vehicles, setVehicles] = useState<VehicleModel[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  const load = useCallback(async () => {
    try {
      setLoading(true);
      const res = await getOnSaleVehicles();
      setVehicles((res.content || []).filter((v) => v.status !== "SOLD" && v.salePrice > 0));
      setError("");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to load sale bikes");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  useEffect(() => {
    return connectInventoryWebSocket(() => {
      // Any inventory change (created/updated/sold) can affect sale list.
      void load();
    });
  }, [load]);

  return { vehicles, loading, error };
}