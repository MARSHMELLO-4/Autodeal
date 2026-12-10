import { useState } from "react";
import "../App.css";
import { ArrowLeft, BadgePercent, MessageCircle, Phone } from "lucide-react";
import { useNavigate } from "react-router-dom";

import Header from "../layout/Header";
import WhyUs from "../layout/Footer";
import VehicleCard from "../vehicle/VehicleCard";
import VehicleDrawer from "../vehicle/VehicleDrawer";
import { useOnSaleVehicles } from "../hooks/useOnSaleVehicles";
import { getVehicle, trackVehicleClick } from "../api/api-client";
import type { SingleVehicleModel } from "../models/singleVehicleModel";
import { useLanguage } from "../i18n/useLanguage";

export default function OnSalePage() {
  const { t } = useLanguage();
  const navigate = useNavigate();
  const { vehicles, loading, error } = useOnSaleVehicles();
  const [selectedVehicle, setSelectedVehicle] = useState<SingleVehicleModel | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);

  function openVehicle(id: string) {
    setDetailLoading(true);
    void trackVehicleClick(id, "on-sale-page");
    getVehicle(id)
      .then(setSelectedVehicle)
      .finally(() => setDetailLoading(false));
  }

  return (
    <main className="relative min-h-screen bg-[var(--paper)] pb-24 sm:pb-0">
      <Header />
      <section className="border-b border-amber-200/70 bg-gradient-to-b from-amber-50/80 to-paper-soft">
        <div className="mx-auto max-w-7xl px-4 py-8 sm:px-6 sm:py-10">
          <button
            type="button"
            onClick={() => navigate("/")}
            className="btn-spring mb-5 inline-flex items-center gap-2 rounded-full bg-white px-4 py-2 text-sm font-semibold text-ink ring-1 ring-hairedge shadow-sm cursor-pointer"
          >
            <ArrowLeft size={16} />
            Back to inventory
          </button>

          <div className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
            <div>
              <div className="mb-1.5 flex items-center gap-2">
                <span className="inline-flex h-8 w-8 items-center justify-center rounded-lg bg-amber-100 text-amber-700 ring-1 ring-amber-200">
                  <BadgePercent size={16} />
                </span>
                <span className="text-[11px] font-bold uppercase tracking-wider text-amber-800">{t("sale")}</span>
              </div>
              <h1 className="font-display text-3xl font-extrabold tracking-tight text-ink sm:text-4xl">
                {t("onSaleSection")}
              </h1>
              <p className="mt-1 text-sm text-moss sm:text-base">{t("onSaleSubtitle")}</p>
            </div>
            <div className="inline-flex items-center self-start rounded-full bg-white px-4 py-2 text-sm font-bold text-ink ring-1 ring-amber-200 shadow-sm">
              {vehicles.length} {t("bikesCount")}
            </div>
          </div>
        </div>
      </section>

      <section className="mx-auto max-w-7xl px-4 py-8 sm:px-6 sm:py-10">
        {error && (
          <div className="mb-6 rounded-2xl border border-red-200 bg-red-50 p-4 text-sm font-medium text-red-600">
            {error}
          </div>
        )}

        {loading && (
          <div className="grid grid-cols-2 gap-3 sm:gap-4 md:grid-cols-3 lg:grid-cols-3 xl:grid-cols-4">
            {Array.from({ length: 8 }).map((_, index) => (
              <div key={index} className="overflow-hidden rounded-2xl border border-hairedge bg-white p-2.5 sm:p-3 shadow-xs">
                <div className="skeleton-shimmer aspect-[4/3] w-full rounded-xl" />
                <div className="mt-3 h-3 w-3/4 rounded-md bg-slate-200/80" />
                <div className="mt-1.5 h-2.5 w-1/2 rounded-md bg-slate-100" />
                <div className="mt-3 h-8 w-full rounded-xl bg-slate-200/80" />
              </div>
            ))}
          </div>
        )}

        {!loading && vehicles.length === 0 && !error && (
          <div className="rounded-3xl border border-dashed border-amber-200 bg-white/70 px-4 py-14 text-center sm:px-6">
            <div className="mx-auto mb-4 flex h-16 w-16 items-center justify-center rounded-2xl bg-amber-50 text-amber-700">
              <BadgePercent size={30} />
            </div>
            <h2 className="font-display text-xl font-bold text-ink">{t("noOnSaleBikes")}</h2>
            <p className="mx-auto mt-1 max-w-sm text-sm text-moss">{t("noOnSaleSub")}</p>
          </div>
        )}

        {!loading && vehicles.length > 0 && (
          <div className="grid grid-cols-2 gap-3 sm:gap-4 md:grid-cols-3 lg:grid-cols-3 xl:grid-cols-4">
            {vehicles.map((vehicle) => (
              <VehicleCard key={vehicle.id} vehicle={vehicle} onOpen={openVehicle} />
            ))}
          </div>
        )}
      </section>

      <section className="border-t border-hairedge bg-paper-soft">
        <WhyUs />
      </section>

      {(selectedVehicle || detailLoading) && (
        <VehicleDrawer vehicle={selectedVehicle} loading={detailLoading} setSelectedVehicle={setSelectedVehicle} />
      )}

      <div className="anim-slide-up fixed bottom-0 inset-x-0 z-30 flex items-center justify-between rounded-t-2xl border-t border-hairedge bg-paper-soft/95 px-4 pt-2.5 shadow-[0_-8px_30px_-12px_rgba(0,0,0,0.25)] backdrop-blur-md sm:hidden" style={{ paddingBottom: "calc(env(safe-area-inset-bottom, 0px) + 10px)" }}>
        <div className="flex flex-col">
          <span className="text-[10px] font-bold uppercase tracking-wider text-moss">{t("showroom")}</span>
          <span className="text-xs font-black text-ink">Shree Ganesh Autodeal</span>
        </div>
        <div className="flex items-center gap-2">
          <a href="https://wa.me/918982883521" target="_blank" rel="noopener noreferrer" className="btn-spring pulse-ring flex items-center gap-1.5 rounded-xl border border-emerald-400 bg-emerald-50 px-4 py-2.5 text-xs font-bold text-emerald-700">
            <MessageCircle size={15} className="text-emerald-600" />
            <span>{t("whatsApp")}</span>
          </a>
          <a href="tel:+918982883521" className="btn-spring flex items-center gap-1.5 rounded-xl bg-gradient-to-br from-maroon-600 to-maroon-800 px-4 py-2.5 text-xs font-bold text-white shadow-md shadow-maroon-900/25">
            <Phone size={14} />
            <span>{t("call")}</span>
          </a>
        </div>
      </div>
    </main>
  );
}